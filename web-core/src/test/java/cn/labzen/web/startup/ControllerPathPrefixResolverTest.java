package cn.labzen.web.startup;

import cn.labzen.web.startup.fixture.DemoController;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * API 路径前缀解析测试。
 */
class ControllerPathPrefixResolverTest {

  @Test
  void prependsConfiguredPrefix() {
    RequestMappingInfo result = ControllerPathPrefixResolver.apply(mappingInfo("demo/custom/{id}"),
                                                                   DemoController.class,
                                                                   Map.of("api", type -> true),
                                                                   null,
                                                                   null);

    Assertions.assertEquals(Set.of("api/demo/custom/{id}"), patterns(result));
  }

  @Test
  void keepsMappingWhenNoPrefixMatches() {
    RequestMappingInfo info = mappingInfo("demo/custom/{id}");
    Predicate<Class<?>> none = type -> false;

    RequestMappingInfo result = ControllerPathPrefixResolver.apply(info, DemoController.class,
                                                                   Map.of("api", none), null, null);

    Assertions.assertSame(info, result);
  }

  @Test
  void resolvesPrefixPlaceholder() {
    String prefix = ControllerPathPrefixResolver.resolve(DemoController.class,
                                                         Map.of("${api.prefix}", type -> true),
                                                         text -> text.equals("${api.prefix}") ? "api" : text);

    Assertions.assertEquals("api", prefix);
  }

  private RequestMappingInfo mappingInfo(String path) {
    return RequestMappingInfo.paths(path)
                             .methods(RequestMethod.POST)
                             .options(new RequestMappingInfo.BuilderConfiguration())
                             .build();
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
