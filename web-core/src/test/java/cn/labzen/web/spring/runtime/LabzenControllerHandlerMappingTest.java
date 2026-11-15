package cn.labzen.web.spring.runtime;

import cn.labzen.web.api.definition.APIVersionCarrier;
import cn.labzen.web.api.controller.StandardController;
import cn.labzen.web.startup.ControllerMethodResolver;
import cn.labzen.web.startup.ControllerVersionOptions;
import cn.labzen.web.startup.fixture.DemoController;
import cn.labzen.web.startup.fixture.DemoDto;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Controller 请求映射定制测试。
 */
class LabzenControllerHandlerMappingTest {

  @Test
  void mapsInterfaceEndpoint() throws NoSuchMethodException {
    LabzenControllerHandlerMapping mapping = mapping(APIVersionCarrier.URI);

    RequestMappingInfo info = mapping.getMappingForMethod(DemoController.class.getMethod("custom", Long.class),
                                                          DemoController.class);

    Assertions.assertNotNull(info);
    Assertions.assertEquals(Set.of("v1/demo/custom/{id}"), patterns(info));
  }

  @Test
  void skipsAbandonedEndpoint() throws NoSuchMethodException {
    LabzenControllerHandlerMapping mapping = mapping(APIVersionCarrier.URI);

    RequestMappingInfo info = mapping.getMappingForMethod(DemoController.class.getMethod("remove", Long.class),
                                                          DemoController.class);

    Assertions.assertNull(info, "弃用端点不应注册请求映射");
  }

  @Test
  void mapsProxyMethodToInterfaceMapping() throws NoSuchMethodException {
    LabzenControllerHandlerMapping mapping = mapping(APIVersionCarrier.URI);
    Class<?> proxyType = Proxy.newProxyInstance(DemoController.class.getClassLoader(),
                                                new Class<?>[]{DemoController.class},
                                                (proxy, method, args) -> null)
                               .getClass();

    RequestMappingInfo info = mapping.getMappingForMethod(proxyType.getMethod("custom", Long.class), proxyType);

    Assertions.assertNotNull(info);
    Assertions.assertEquals(Set.of("v1/demo/custom/{id}"), patterns(info));
  }

  @Test
  void appliesApiPathPrefixTogetherWithVersion() throws NoSuchMethodException {
    LabzenControllerHandlerMapping mapping = mapping(APIVersionCarrier.URI);
    mapping.setPathPrefixes(Map.of("api", type -> true));

    RequestMappingInfo info = mapping.getMappingForMethod(DemoController.class.getMethod("custom", Long.class),
                                                          DemoController.class);

    Assertions.assertNotNull(info);
    Assertions.assertEquals(Set.of("api/v1/demo/custom/{id}"), patterns(info));
  }

  @Test
  void resolvesGenericParametersAgainstControllerInterface() throws NoSuchMethodException {
    Object proxy = Proxy.newProxyInstance(DemoController.class.getClassLoader(),
                                          new Class<?>[]{DemoController.class},
                                          (instance, method, args) -> null);
    Method endpoint = ControllerMethodResolver.resolve(DemoController.class,
                                                       StandardController.class.getMethod("edit", Object.class,
                                                                                          Object.class));

    HandlerMethod handlerMethod = new LabzenControllerHandlerMapping.ControllerHandlerMethod(proxy, endpoint,
                                                                                             DemoController.class);

    MethodParameter[] parameters = handlerMethod.getMethodParameters();
    Assertions.assertEquals(DemoController.class, handlerMethod.getBeanType());
    Assertions.assertEquals(Long.class, parameters[0].getParameterType(), "主键类型应解析为泛型实参");
    Assertions.assertEquals(DemoDto.class, parameters[1].getParameterType(), "资源类型应解析为泛型实参");
  }

  private LabzenControllerHandlerMapping mapping(APIVersionCarrier carrier) {
    ControllerVersionOptions options = new ControllerVersionOptions(true, carrier, "v", 1, "app", "version");
    return new LabzenControllerHandlerMapping(options);
  }

  private Set<String> patterns(RequestMappingInfo info) {
    Assertions.assertNotNull(info.getPathPatternsCondition());
    return info.getPathPatternsCondition()
               .getPatternValues()
               .stream()
               .map(value -> value.startsWith("/") ? value.substring(1) : value)
               .collect(Collectors.toSet());
  }
}
