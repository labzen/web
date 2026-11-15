package cn.labzen.web.startup;

import cn.labzen.web.api.definition.APIVersionCarrier;
import cn.labzen.web.startup.fixture.DemoController;
import cn.labzen.web.startup.fixture.VersionedController;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

import java.lang.reflect.Method;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * API 版本落型测试。
 */
class ControllerVersionResolverTest {

  @Test
  void uriCarrierPrependsVersionPath() throws NoSuchMethodException {
    RequestMappingInfo result = apply(APIVersionCarrier.URI, options(APIVersionCarrier.URI), "demo/custom/{id}",
                                      DemoController.class.getMethod("custom", Long.class), DemoController.class);

    Assertions.assertEquals(Set.of("v1/demo/custom/{id}"), patterns(result));
  }

  @Test
  void headerCarrierAddsVndMediaType() throws NoSuchMethodException {
    RequestMappingInfo result = apply(APIVersionCarrier.HEADER, options(APIVersionCarrier.HEADER), "demo/custom/{id}",
                                      DemoController.class.getMethod("custom", Long.class), DemoController.class);

    Assertions.assertEquals(Set.of("demo/custom/{id}"), patterns(result));
    Assertions.assertEquals(Set.of("application/vnd.app.v1+json"), produces(result));
  }

  @Test
  void parameterCarrierAddsVersionParam() throws NoSuchMethodException {
    RequestMappingInfo result = apply(APIVersionCarrier.PARAMETER, options(APIVersionCarrier.PARAMETER),
                                      "demo/custom/{id}",
                                      DemoController.class.getMethod("custom", Long.class), DemoController.class);

    Assertions.assertEquals(Set.of("demo/custom/{id}"), patterns(result));
    Assertions.assertTrue(params(result).contains("version=v1"));
  }

  @Test
  void keepsMappingUntouchedWhenDisabled() throws NoSuchMethodException {
    RequestMappingInfo info = mappingInfo("demo/custom/{id}");
    Method endpoint = DemoController.class.getMethod("custom", Long.class);

    ControllerVersionOptions disabled = new ControllerVersionOptions(false, APIVersionCarrier.URI, "v", 1, "app",
                                                                     "version");
    Assertions.assertSame(info, ControllerVersionResolver.apply(info, endpoint, DemoController.class, disabled,
                                                               null));

    ControllerVersionOptions carrierDisabled = new ControllerVersionOptions(true, APIVersionCarrier.DISABLE, "v", 1,
                                                                            "app", "version");
    Assertions.assertSame(info, ControllerVersionResolver.apply(info, endpoint, DemoController.class,
                                                               carrierDisabled, null));
  }

  @Test
  void methodLevelVersionWinsOverClassLevel() throws NoSuchMethodException {
    RequestMappingInfo method = apply(APIVersionCarrier.URI, options(APIVersionCarrier.URI), "versioned/legacy",
                                      VersionedController.class.getMethod("legacy", Long.class),
                                      VersionedController.class);
    RequestMappingInfo type = apply(APIVersionCarrier.URI, options(APIVersionCarrier.URI), "versioned/upgrade",
                                    VersionedController.class.getMethod("upgrade", Long.class),
                                    VersionedController.class);

    Assertions.assertEquals(Set.of("v8/versioned/legacy"), patterns(method));
    Assertions.assertEquals(Set.of("v3/versioned/upgrade"), patterns(type));
  }

  private RequestMappingInfo apply(APIVersionCarrier carrier,
                                   ControllerVersionOptions options,
                                   String path,
                                   Method endpoint,
                                   Class<?> controllerType) {
    return ControllerVersionResolver.apply(mappingInfo(path), endpoint, controllerType, options, null);
  }

  private RequestMappingInfo mappingInfo(String path) {
    return RequestMappingInfo.paths(path)
                             .methods(RequestMethod.POST)
                             .options(new RequestMappingInfo.BuilderConfiguration())
                             .build();
  }

  private ControllerVersionOptions options(APIVersionCarrier carrier) {
    return new ControllerVersionOptions(true, carrier, "v", 1, "app", "version");
  }

  private Set<String> patterns(RequestMappingInfo info) {
    Assertions.assertNotNull(info.getPathPatternsCondition());
    return info.getPathPatternsCondition()
               .getPatternValues()
               .stream()
               .map(value -> value.startsWith("/") ? value.substring(1) : value)
               .collect(Collectors.toSet());
  }

  private Set<String> produces(RequestMappingInfo info) {
    return info.getProducesCondition()
               .getExpressions()
               .stream()
               .map(Object::toString)
               .collect(Collectors.toSet());
  }

  private Set<String> params(RequestMappingInfo info) {
    return info.getParamsCondition()
               .getExpressions()
               .stream()
               .map(Object::toString)
               .collect(Collectors.toSet());
  }
}
