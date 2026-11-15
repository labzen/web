package cn.labzen.web.startup;

import cn.labzen.web.meta.WebCoreConfiguration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;

import java.util.Optional;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 启动前预检的行为矩阵测试。
 */
class ControllerStartupPrecheckTest {

  private static final String META_PATTERN = "classpath*:META-INF/labzen/*.meta.json";

  @Test
  void reportsConflictWhenStartupEnabledAndArtifactPresent() throws Exception {
    WebCoreConfiguration configuration = configuration(true, "");
    ResourcePatternResolver resolver = resolverContainingMetaJson();

    Optional<String> conflict = ControllerStartupPrecheck.detectConflict(configuration, resolver);

    Assertions.assertTrue(conflict.isPresent(), "命中产物时应返回冲突消息");
    Assertions.assertTrue(conflict.get().contains("Demo.meta.json"), "冲突消息应包含命中清单");
    Assertions.assertTrue(conflict.get().contains("enable-startup-initialize"), "冲突消息应包含处置建议");
  }

  @Test
  void reportsNothingWhenStartupEnabledAndNoArtifact() throws Exception {
    WebCoreConfiguration configuration = configuration(true, "");
    ResourcePatternResolver resolver = emptyResolver();

    Assertions.assertTrue(ControllerStartupPrecheck.detectConflict(configuration, resolver).isEmpty());
  }

  @Test
  void reportsNothingWhenStartupDisabled() throws Exception {
    WebCoreConfiguration configuration = configuration(false, "");
    ResourcePatternResolver resolver = resolverContainingMetaJson();

    Assertions.assertTrue(ControllerStartupPrecheck.detectConflict(configuration, resolver).isEmpty(),
        "启动期处理关闭时不检测产物");
  }

  @Test
  void reportsNothingWhenStartupDisabledAndNoArtifact() throws Exception {
    WebCoreConfiguration configuration = configuration(false, "");
    ResourcePatternResolver resolver = emptyResolver();

    Assertions.assertTrue(ControllerStartupPrecheck.detectConflict(configuration, resolver).isEmpty());
  }

  @Test
  void detectsDocClassWhenScanPackagesConfigured() throws Exception {
    WebCoreConfiguration configuration = configuration(true, "com.example.order");
    Resource docResource = mock(Resource.class);
    when(docResource.getDescription()).thenReturn("classpath:com/example/order/MenuControllerDoc.class");

    ResourcePatternResolver resolver = emptyResolver();
    when(resolver.getResources("classpath*:com/example/order/**/*ControllerDoc.class"))
        .thenReturn(new Resource[]{docResource});

    Optional<String> conflict = ControllerStartupPrecheck.detectConflict(configuration, resolver);

    Assertions.assertTrue(conflict.isPresent());
    Assertions.assertTrue(conflict.get().contains("MenuControllerDoc.class"));
  }

  private WebCoreConfiguration configuration(boolean enabled, String scanPackages) {
    WebCoreConfiguration configuration = mock(WebCoreConfiguration.class);
    when(configuration.enableStartupInitialize()).thenReturn(enabled);
    when(configuration.controllerScanPackages()).thenReturn(scanPackages);
    return configuration;
  }

  private ResourcePatternResolver emptyResolver() throws Exception {
    ResourcePatternResolver resolver = mock(ResourcePatternResolver.class);
    when(resolver.getResources(anyString())).thenReturn(new Resource[0]);
    return resolver;
  }

  private ResourcePatternResolver resolverContainingMetaJson() throws Exception {
    Resource resource = mock(Resource.class);
    when(resource.getDescription()).thenReturn("classpath:META-INF/labzen/Demo.meta.json");

    ResourcePatternResolver resolver = emptyResolver();
    when(resolver.getResources(META_PATTERN)).thenReturn(new Resource[]{resource});
    return resolver;
  }
}
