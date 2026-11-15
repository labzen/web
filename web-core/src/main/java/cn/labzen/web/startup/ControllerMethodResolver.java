package cn.labzen.web.startup;

import cn.labzen.web.api.annotation.LabzenRestController;
import org.springframework.core.annotation.AnnotatedElementUtils;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Controller 接口方法解析器。
 * <p>
 * 实现物（动态代理或生成类）上的方法不承载注解与泛型签名，端点语义一律以接口方法为准。
 * 本类把实现物上的方法还原为声明它的接口方法，并确定实现物对应的 Controller 接口。
 * <p>
 * 解析结果按 {@link ClassValue} 缓存：缓存随类型卸载一并释放，热部署重启不会复用旧类型。
 */
public final class ControllerMethodResolver {

  private static final ClassValue<Map<Method, Optional<Method>>> ENDPOINT_CACHE = new ClassValue<>() {

    @Override
    protected Map<Method, Optional<Method>> computeValue(Class<?> type) {
      return new ConcurrentHashMap<>();
    }
  };

  private static final ClassValue<Optional<Class<?>>> CONTROLLER_TYPE_CACHE = new ClassValue<>() {

    @Override
    protected Optional<Class<?>> computeValue(Class<?> type) {
      return Optional.ofNullable(findControllerType(type));
    }
  };

  private ControllerMethodResolver() {
  }

  /**
   * 判断是否为框架自带的端点控制器
   * <p>
   * 文档、健康检查等设施端点的映射不参与业务 API 的路径前缀与版本落型。
   *
   * @param type 控制器类型
   * @return 属于框架设施返回 {@code true}
   */
  public static boolean isFrameworkEndpoint(Class<?> type) {
    if (type == null) {
      return false;
    }
    String name = type.getName();
    return name.startsWith("org.springdoc.")
           || name.startsWith("org.springframework.")
           || name.startsWith("top.nextdoc4j.");
  }

  /**
   * 把实现物上的方法还原为接口方法
   *
   * @param handlerType 实现物类型，可为 Controller 接口本身
   * @param method      实现物上的方法
   * @return 接口方法；实现物未实现任何同名接口方法时返回 {@code null}
   */
  public static Method resolve(Class<?> handlerType, Method method) {
    if (handlerType == null || method == null) {
      return null;
    }
    if (method.getDeclaringClass().isInterface()) {
      return method;
    }
    return ENDPOINT_CACHE.get(handlerType)
                         .computeIfAbsent(method,
                                          candidate -> Optional.ofNullable(findEndpointMethod(handlerType, candidate)))
                         .orElse(null);
  }

  /**
   * 实现物对应的 Controller 接口
   *
   * @param handlerType 实现物类型
   * @return 标注 {@code @LabzenRestController} 的接口；实现物本身是常规业务类时返回该类型
   */
  public static Class<?> resolveControllerType(Class<?> handlerType) {
    if (handlerType == null) {
      return null;
    }
    return CONTROLLER_TYPE_CACHE.get(handlerType).orElse(handlerType);
  }

  /**
   * 判断类型是否为启动期实现的 Controller 接口
   */
  public static boolean isLabzenController(Class<?> type) {
    return type != null && type.isInterface() && AnnotatedElementUtils.hasAnnotation(type, LabzenRestController.class);
  }

  private static Class<?> findControllerType(Class<?> handlerType) {
    if (handlerType.isInterface()) {
      return handlerType;
    }
    for (Class<?> type : interfaceHierarchy(handlerType)) {
      if (isLabzenController(type)) {
        return type;
      }
    }
    return null;
  }

  private static Method findEndpointMethod(Class<?> handlerType, Method method) {
    String name = method.getName();
    Class<?>[] parameterTypes = method.getParameterTypes();
    for (Class<?> type : interfaceHierarchy(handlerType)) {
      Method candidate = findDeclaredMethod(type, name, parameterTypes);
      if (candidate != null) {
        return candidate;
      }
    }
    return null;
  }

  /**
   * 在单个接口的声明方法中查找与实现物方法签名对应的接口方法
   * <p>
   * 泛型实参在接口方法上已被擦除，实现物的参数类型可能是其父类型（如 {@code Object}），
   * 因此按可赋值关系匹配；同一接口内优先非桥接方法，其次精确匹配。
   */
  private static Method findDeclaredMethod(Class<?> type, String name, Class<?>[] parameterTypes) {
    Method bridged = null;
    Method assignableBridged = null;
    for (Method candidate : type.getDeclaredMethods()) {
      if (Modifier.isStatic(candidate.getModifiers()) || !candidate.getName().equals(name)) {
        continue;
      }
      Class<?>[] candidateTypes = candidate.getParameterTypes();
      if (candidateTypes.length != parameterTypes.length) {
        continue;
      }
      boolean exact = Arrays.equals(candidateTypes, parameterTypes);
      boolean assignable = assignable(candidateTypes, parameterTypes);
      if (!exact && !assignable) {
        continue;
      }
      if (!candidate.isSynthetic()) {
        return candidate;
      }
      if (exact && bridged == null) {
        bridged = candidate;
      } else if (assignableBridged == null) {
        assignableBridged = candidate;
      }
    }
    return bridged != null ? bridged : assignableBridged;
  }

  private static boolean assignable(Class<?>[] candidateTypes, Class<?>[] parameterTypes) {
    for (int i = 0; i < candidateTypes.length; i++) {
      Class<?> candidateType = candidateTypes[i];
      Class<?> parameterType = parameterTypes[i];
      if (!candidateType.isAssignableFrom(parameterType) && !parameterType.isAssignableFrom(candidateType)) {
        return false;
      }
    }
    return true;
  }

  private static Set<Class<?>> interfaceHierarchy(Class<?> handlerType) {
    Set<Class<?>> types = new LinkedHashSet<>();
    Deque<Class<?>> queue = new ArrayDeque<>();
    if (handlerType.isInterface()) {
      queue.add(handlerType);
    } else {
      queue.addAll(Arrays.asList(handlerType.getInterfaces()));
    }

    while (!queue.isEmpty()) {
      Class<?> type = queue.poll();
      if (!types.add(type)) {
        continue;
      }
      queue.addAll(Arrays.asList(type.getInterfaces()));
    }
    return types;
  }
}
