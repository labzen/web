package cn.labzen.web.doc;

import cn.labzen.meta.LabzenMetaInitializer;
import cn.labzen.meta.Labzens;
import cn.labzen.meta.component.DeclaredComponent;
import cn.labzen.web.doc.meta.WebDocConfiguration;
import cn.labzen.web.doc.meta.WebDocMeta;
import cn.labzen.web.doc.spring.WebDocProperties;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.util.ServiceLoader;
import java.util.stream.StreamSupport;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * C4：web-doc 的配置接口需经组件声明纳入 labzen 配置注册表，业务方无需引入 web-core 即可读取覆盖项。
 */
class WebDocMetaTest {

  @Test
  void declaredComponentIsDiscoverable() {
    WebDocMeta meta = StreamSupport.stream(ServiceLoader.load(DeclaredComponent.class).spliterator(), false)
        .filter(WebDocMeta.class::isInstance)
        .map(WebDocMeta.class::cast)
        .findFirst()
        .orElseThrow();
    assertThat(meta.mark()).isEqualTo("Labzen-Web-Doc");
    assertThat(meta.packageBased()).isEqualTo("cn.labzen.web.doc");
  }

  @Test
  void configuredInterfaceIsReadableAfterMetaInitialization() {
    try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
      new LabzenMetaInitializer().initialize(context);
      WebDocConfiguration configuration = Labzens.configurationWith(WebDocConfiguration.class);
      assertThat(configuration.enabled()).isTrue();
      assertThat(configuration.mismatchPolicy()).isEqualTo(MismatchPolicy.WARN);
      assertThat(configuration.mergePolicy()).isEqualTo(MergePolicy.MERGE_FILL);
      assertThat(new WebDocProperties().getMergePolicy()).isEqualTo(MergePolicy.MERGE_FILL);
    }
  }
}
