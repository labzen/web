package cn.labzen.web.doc;

import io.swagger.v3.oas.models.OpenAPI;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T3.5 代码级验证：{@link LabzenGlobalOpenApiCustomizer} 登记标准响应信封组件与 200 口径（SpringDoc 2.6.0 英式 customise）。
 */
class LabzenGlobalOpenApiCustomizerTest {

  @Test
  void registersEnvelopeComponentsAnd200Response() {
    LabzenGlobalOpenApiCustomizer customizer = new LabzenGlobalOpenApiCustomizer();
    OpenAPI openApi = new OpenAPI();
    customizer.customise(openApi);

    assertNotNull(openApi.getComponents());
    java.util.Map<String, io.swagger.v3.oas.models.media.Schema> schemas = openApi.getComponents().getSchemas();
    assertNotNull(schemas);
    assertTrue(schemas.containsKey("Meta"), "应登记 Meta 组件");
    assertTrue(schemas.containsKey("Pagination"), "应登记 Pagination 组件");
    assertTrue(schemas.containsKey("Cache"), "应登记 Cache 组件");
    assertTrue(schemas.containsKey("Security"), "应登记 Security 组件");
    assertTrue(openApi.getComponents().getResponses().containsKey("200"), "应登记标准 200 响应口径");
  }
}
