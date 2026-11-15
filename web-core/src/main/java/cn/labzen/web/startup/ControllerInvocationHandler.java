package cn.labzen.web.startup;

import cn.labzen.web.startup.model.ControllerContract;
import cn.labzen.web.startup.model.EndpointModel;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.NoUniqueBeanDefinitionException;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.util.ClassUtils;
import org.springframework.util.ReflectionUtils;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Controller 接口实现物上的方法分派处理器。
 * <p>
 * 接收代理方法调用，按契约找到业务服务目标与目标方法，把调用转发给业务服务。
 * 业务服务在首次调用时从容器解析并缓存，避免启动期提前实例化。
 */
public final class ControllerInvocationHandler implements InvocationHandler {

  private final ControllerContract contract;

  private final ConfigurableListableBeanFactory beanFactory;

  private final Map<Class<?>, Object> targets = new ConcurrentHashMap<>();

  private final Map<Method, Method> targetMethods = new ConcurrentHashMap<>();

  public ControllerInvocationHandler(ControllerContract contract, ConfigurableListableBeanFactory beanFactory) {
    this.contract = contract;
    this.beanFactory = beanFactory;
  }

  @Override
  public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
    if (method.getDeclaringClass() == Object.class) {
      return invokeObjectMethod(proxy, method, args);
    }

    EndpointModel endpoint = findEndpoint(method);
    if (endpoint == null) {
      throw new IllegalStateException("接口方法未出现在 Controller 契约中：" + method.toGenericString());
    }

    Object target = resolveTarget(endpoint);
    Method targetMethod = resolveTargetMethod(endpoint, target, args);
    try {
      return targetMethod.invoke(target, args);
    } catch (InvocationTargetException e) {
      Throwable cause = e.getCause();
      throw (cause != null) ? cause : e;
    }
  }

  private Object invokeObjectMethod(Object proxy, Method method, Object[] args) {
    return switch (method.getName()) {
      case "equals" -> proxy == args[0];
      case "hashCode" -> System.identityHashCode(proxy);
      case "toString" -> "LabzenControllerProxy[" + contract.interfaceType().getName() + "]";
      default -> throw new IllegalStateException("不支持的 Object 方法：" + method.getName());
    };
  }

  private EndpointModel findEndpoint(Method method) {
    for (EndpointModel endpoint : contract.endpoints()) {
      Method declared = endpoint.method();
      if (declared.getName().equals(method.getName())
          && declared.getParameterCount() == method.getParameterCount()) {
        return endpoint;
      }
    }
    return null;
  }

  private Object resolveTarget(EndpointModel endpoint) {
    if (endpoint.customCall()) {
      return resolveBean(endpoint.callTargetType(), null);
    }
    String beanName = contract.service().beanNameSpecified() ? contract.service().beanName() : null;
    return resolveBean(contract.service().serviceType(), beanName);
  }

  private Object resolveBean(Class<?> type, String beanName) {
    Object cached = targets.get(type);
    if (cached != null) {
      return cached;
    }
    Object resolved = lookupBean(type, beanName);
    Object existing = targets.putIfAbsent(type, resolved);
    return existing != null ? existing : resolved;
  }

  private Object lookupBean(Class<?> type, String beanName) {
    if (beanName != null && !beanName.isBlank()) {
      if (!beanFactory.containsBean(beanName)) {
        throw new IllegalStateException(
            "指定的业务服务 Bean 不存在：" + beanName + "，请检查 @LabzenRestController(serviceBeanName) 与容器注册："
                + contract.interfaceType().getName());
      }
      return beanFactory.getBean(beanName, type);
    }

    try {
      return beanFactory.getBean(type);
    } catch (NoUniqueBeanDefinitionException e) {
      throw new IllegalStateException(
          "业务服务类型在容器中存在多个 Bean，请通过 @LabzenRestController(serviceBeanName) 指定：" + type.getName(), e);
    } catch (NoSuchBeanDefinitionException e) {
      throw new IllegalStateException("业务服务未在容器中注册：" + type.getName(), e);
    }
  }

  private Method resolveTargetMethod(EndpointModel endpoint, Object target, Object[] args) {
    Method cached = targetMethods.get(endpoint.method());
    if (cached != null) {
      return cached;
    }

    Method resolved = lookupTargetMethod(endpoint, target, args);
    Method existing = targetMethods.putIfAbsent(endpoint.method(), resolved);
    return existing != null ? existing : resolved;
  }

  private Method lookupTargetMethod(EndpointModel endpoint, Object target, Object[] args) {
    String name = endpoint.resolvedTargetMethodName();
    Class<?> targetType = ClassUtils.getUserClass(target);

    Method method = ClassUtils.getMethodIfAvailable(targetType, name, endpoint.method().getParameterTypes());
    if (method == null) {
      method = findByArguments(targetType, name, args);
    }
    if (method == null) {
      method = findByNameAndArity(targetType, name, endpoint.method().getParameterCount());
    }
    if (method == null) {
      throw new IllegalStateException("业务服务上不存在可调用的目标方法：" + targetType.getName() + "#" + name
                                          + "，来源接口：" + contract.interfaceType().getName());
    }

    ReflectionUtils.makeAccessible(method);
    return method;
  }

  private Method findByArguments(Class<?> targetType, String name, Object[] args) {
    int arity = (args == null) ? 0 : args.length;
    for (Method candidate : targetType.getMethods()) {
      if (!candidate.getName().equals(name) || candidate.getParameterCount() != arity) {
        continue;
      }
      if (argumentsMatch(candidate.getParameterTypes(), args)) {
        return candidate;
      }
    }
    return null;
  }

  private boolean argumentsMatch(Class<?>[] parameterTypes, Object[] args) {
    if (args == null) {
      return parameterTypes.length == 0;
    }
    for (int i = 0; i < parameterTypes.length; i++) {
      Object arg = args[i];
      if (arg == null) {
        if (parameterTypes[i].isPrimitive()) {
          return false;
        }
        continue;
      }
      if (!parameterTypes[i].isInstance(arg)) {
        return false;
      }
    }
    return true;
  }

  private Method findByNameAndArity(Class<?> targetType, String name, int arity) {
    Method matched = null;
    for (Method candidate : targetType.getMethods()) {
      if (!candidate.getName().equals(name) || candidate.getParameterCount() != arity) {
        continue;
      }
      if (matched != null) {
        return null;
      }
      matched = candidate;
    }
    return matched;
  }
}
