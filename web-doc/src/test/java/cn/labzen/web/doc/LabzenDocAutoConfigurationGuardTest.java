package cn.labzen.web.doc;

import cn.labzen.web.doc.spring.LabzenDocAutoConfiguration;
import cn.labzen.web.doc.spring.LabzenDocDiagnostics;
import cn.labzen.web.doc.spring.WebDocModelConverter;
import cn.labzen.web.doc.spring.WebDocProperties;
import org.junit.jupiter.api.Test;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.annotation.AnnotationUtils;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * C7：未引入 SpringDoc 的业务工程不应因 web-doc 装配而抛 {@code ClassNotFoundException}。
 * <p>
 * 自动装配必须经 {@link ConditionalOnClass} 门控，使 SpringDoc 缺失时被跳过（而非硬链接失败）；
 * 同时由 {@link LabzenDocDiagnostics} 输出接入提示。阳性装载（含 SpringDoc）已由
 * {@code ApiDocAcceptanceTest} / {@code IntegrationSmokeTest} 在真实 Boot 上下文中覆盖；
 * 本测试覆盖负向（缺失 SpringDoc）的门控、诊断与启动安全。
 * <p>
 * 负向 classpath 通过 {@link FilteredClassLoader} 排除整个 SpringDoc / Swagger 包，模拟业务工程
 * 未引入 SpringDoc 的场景。
 */
class LabzenDocAutoConfigurationGuardTest {

  private final ApplicationContextRunner runner = new ApplicationContextRunner()
      .withConfiguration(AutoConfigurations.of(LabzenDocAutoConfiguration.class));

  @Test
  void guardsOnOperationCustomizer() {
    ConditionalOnClass anno = AnnotationUtils.findAnnotation(LabzenDocAutoConfiguration.class, ConditionalOnClass.class);
    assertThat(anno).isNotNull();
    assertThat(anno.value()).contains(OperationCustomizer.class);
  }

  @Test
  void withoutSpringDoc_configurationExcludedAndContextStarts() {
    runner.withClassLoader(new FilteredClassLoader("org.springdoc", "io.swagger.v3"))
        .run(context -> {
          // 启动异常由 runner 收集到 startupFailure 而非抛出，须显式断言上下文启动成功
          assertThat(context).hasNotFailed();
          assertThat(context).doesNotHaveBean(LabzenDocAutoConfiguration.class);
          assertThat(context).doesNotHaveBean(WebDocProperties.class);
          assertThat(context).doesNotHaveBean(WebDocModelConverter.class);
        });
  }

  @Test
  void withoutSpringDoc_reportsMissingDependency() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(LabzenDocDiagnostics.class))
        .withClassLoader(new FilteredClassLoader("org.springdoc", "io.swagger.v3"))
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context).hasSingleBean(LabzenDocDiagnostics.class);
          assertThat(context).hasSingleBean(InitializingBean.class);
          assertThat(LabzenDocDiagnostics.HINT).contains("springdoc-openapi-starter-webmvc-api");
        });
  }

  @Test
  void withSpringDoc_diagnosticsNotLoaded() {
    new ApplicationContextRunner()
        .withConfiguration(AutoConfigurations.of(LabzenDocDiagnostics.class))
        .run(context -> {
          assertThat(context).hasNotFailed();
          assertThat(context).doesNotHaveBean(LabzenDocDiagnostics.class);
        });
  }

  @Test
  void diagnosticsRegisteredInAutoConfigurationImports() throws Exception {
    try (var in = getClass().getClassLoader().getResourceAsStream(
        "META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports")) {
      assertThat(in).isNotNull();
      String imports = new String(in.readAllBytes(), StandardCharsets.UTF_8);
      assertThat(imports).contains("cn.labzen.web.doc.spring.LabzenDocDiagnostics");
    }
  }
}
