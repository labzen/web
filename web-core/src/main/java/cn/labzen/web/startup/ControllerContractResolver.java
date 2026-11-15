package cn.labzen.web.startup;

import cn.labzen.web.api.annotation.Abandoned;
import cn.labzen.web.api.annotation.Call;
import cn.labzen.web.api.controller.LabzenController;
import cn.labzen.web.api.controller.SimplestController;
import cn.labzen.web.api.controller.StandardController;
import cn.labzen.web.startup.model.ControllerContract;
import cn.labzen.web.startup.model.EndpointModel;
import cn.labzen.web.startup.model.ServiceTarget;
import org.springframework.core.GenericTypeResolver;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Controller 接口契约解析器。
 * <p>
 * 从接口继承链解析业务服务类型，收集端点及其调用语义，产出可供校验与实现共用的契约。
 */
public final class ControllerContractResolver {

  private ControllerContractResolver() {
  }

  /**
   * 解析 Controller 接口契约
   *
   * @param interfaceType    业务 Controller 接口
   * @param serviceBeanName  {@code @LabzenRestController.serviceBeanName} 的取值，可为空
   * @return 契约
   * @throws ControllerContractException 接口不合法时抛出
   */
  public static ControllerContract resolve(Class<?> interfaceType, String serviceBeanName) {
    verifyInterface(interfaceType);
    verifyInheritance(interfaceType);

    ServiceTarget service = new ServiceTarget(resolveServiceType(interfaceType), serviceBeanName);
    List<EndpointModel> endpoints = collectEndpoints(interfaceType);
    if (endpoints.isEmpty()) {
      throw new ControllerContractException(
          "接口未声明任何带请求映射注解的端点：" + interfaceType.getName());
    }
    return new ControllerContract(interfaceType, service, List.copyOf(endpoints));
  }

  private static void verifyInterface(Class<?> interfaceType) {
    if (!interfaceType.isInterface()) {
      throw new ControllerContractException("标注 @LabzenRestController 的类型必须是接口：" + interfaceType.getName());
    }
  }

  private static void verifyInheritance(Class<?> interfaceType) {
    if (!LabzenController.class.isAssignableFrom(interfaceType)) {
      throw new ControllerContractException(
          "标注 @LabzenRestController 的接口必须继承 LabzenController 子接口：" + interfaceType.getName());
    }
  }

  private static Class<?> resolveServiceType(Class<?> interfaceType) {
    Class<?>[] standardArguments = GenericTypeResolver.resolveTypeArguments(interfaceType,
                                                                           StandardController.class);
    if (standardArguments != null && standardArguments.length > 0 && standardArguments[0] != null) {
      return standardArguments[0];
    }

    Class<?>[] simplestArguments = GenericTypeResolver.resolveTypeArguments(interfaceType,
                                                                           SimplestController.class);
    if (simplestArguments != null && simplestArguments.length > 0 && simplestArguments[0] != null) {
      return simplestArguments[0];
    }

    throw new ControllerContractException(
        "无法从继承链解析业务服务类型（BS），请继承 StandardController<BS, RB, ID> 或 SimplestController<BS>："
            + interfaceType.getName());
  }

  private static List<EndpointModel> collectEndpoints(Class<?> interfaceType) {
    List<Method> methods = new ArrayList<>();
    for (Method method : interfaceType.getMethods()) {
      if (isEndpoint(method)) {
        methods.add(method);
      }
    }
    methods.sort(Comparator.comparing(Method::getName).thenComparing(method -> method.getParameterCount()));

    List<EndpointModel> endpoints = new ArrayList<>(methods.size());
    for (Method method : methods) {
      endpoints.add(toEndpoint(method));
    }
    return endpoints;
  }

  private static boolean isEndpoint(Method method) {
    if (method.getDeclaringClass() == Object.class) {
      return false;
    }
    if (Modifier.isStatic(method.getModifiers())) {
      return false;
    }
    if (!Modifier.isAbstract(method.getModifiers())) {
      return false;
    }
    return AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class);
  }

  private static EndpointModel toEndpoint(Method method) {
    Call call = AnnotatedElementUtils.findMergedAnnotation(method, Call.class);
    Class<?> callTargetType = call == null ? void.class : call.target();
    String callTargetMethod = call == null ? "" : call.method();
    boolean abandoned = AnnotatedElementUtils.hasAnnotation(method, Abandoned.class);
    return new EndpointModel(method, callTargetType, callTargetMethod, abandoned);
  }
}
