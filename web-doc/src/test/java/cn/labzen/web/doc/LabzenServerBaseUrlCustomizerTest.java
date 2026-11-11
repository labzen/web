package cn.labzen.web.doc;

import cn.labzen.web.doc.spring.LabzenServerBaseUrlCustomizer;

import org.junit.jupiter.api.Test;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.MapPropertySource;
import org.springframework.core.env.StandardEnvironment;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * {@link LabzenServerBaseUrlCustomizer} 在基址路径段上追加 API 前缀（customize 返回改造后基址）。
 */
class LabzenServerBaseUrlCustomizerTest {

  @Test
  void appendsApiPrefixToPath() {
    StandardEnvironment env = new StandardEnvironment();
    ((ConfigurableEnvironment) env).getPropertySources()
        .addFirst(new MapPropertySource("test", Map.of("web.doc.server.api-prefix", "/api")));
    LabzenServerBaseUrlCustomizer customizer = new LabzenServerBaseUrlCustomizer(env);

    assertEquals("http://localhost:8080/api",
        customizer.customize("http://localhost:8080", null));
  }

  @Test
  void keepsUrlWhenPrefixBlank() {
    StandardEnvironment env = new StandardEnvironment();
    ((ConfigurableEnvironment) env).getPropertySources()
        .addFirst(new MapPropertySource("test", Map.of("web.doc.server.api-prefix", "")));
    LabzenServerBaseUrlCustomizer customizer = new LabzenServerBaseUrlCustomizer(env);

    assertEquals("http://localhost:8080/x",
        customizer.customize("http://localhost:8080/x", null));
  }
}
