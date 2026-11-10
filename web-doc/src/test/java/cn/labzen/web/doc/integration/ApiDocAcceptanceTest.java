package cn.labzen.web.doc.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.nio.charset.StandardCharsets;
import java.util.Set;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T4.2 验收：基线文档 §8 验收标准（运行期可自动化的部分）。
 * 复用 {@code integration} 包的 {@code TestApplication} 启动 Spring Boot 上下文。
 */
@SpringBootTest
@AutoConfigureMockMvc
class ApiDocAcceptanceTest {

  @Autowired
  private MockMvc mockMvc;

  @Autowired
  private RequestMappingHandlerMapping handlerMapping;

  private static final ObjectMapper MAPPER = new ObjectMapper();

  @Test
  void acceptanceCriteria() throws Exception {
    String json = mockMvc.perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

    JsonNode root = MAPPER.readTree(json);

    // C1：中文操作 description 出现在 /v3/api-docs
    assertTrue(json.contains("这是一个自定义方法的Javadoc描述"),
        "C1: 中文操作 description 应出现在 /v3/api-docs");

    // C2：标准响应信封 —— components.schemas 含 Meta / Pagination / Cache / Security，并登记 200 响应
    JsonNode schemas = root.path("components").path("schemas");
    assertTrue(schemas.has("Meta"), "C2: 应登记 Meta 信封 schema");
    assertTrue(schemas.has("Pagination"), "C2: 应登记 Pagination 信封 schema");
    assertTrue(schemas.has("Cache"), "C2: 应登记 Cache 信封 schema");
    assertTrue(schemas.has("Security"), "C2: 应登记 Security 信封 schema");
    JsonNode responses = root.path("components").path("responses");
    assertTrue(responses.has("200"), "C2: 应登记标准 200 信封响应");
    assertTrue(responses.path("200").path("description").asText().contains("标准响应信封"),
        "C2: 200 响应应为标准信封描述");

    // C3：/v3/api-docs 的 paths 与运行时 RequestMappingHandlerMapping 注册结果一致
    // （仅比较被测控制器 /sample 下的路径，排除 Boot 自动注册的 /error 等，避免无关路径干扰）
    Set<String> openApiPaths = toSet(root.path("paths")).stream()
        .filter(p -> p.startsWith("/sample"))
        .collect(Collectors.toSet());
    Set<String> registeredPaths = handlerMapping.getHandlerMethods().keySet().stream()
        .flatMap(info -> info.getPatternValues().stream())
        .filter(p -> p.startsWith("/sample"))
        .collect(Collectors.toSet());
    for (String p : registeredPaths) {
      assertTrue(openApiPaths.contains(p), "C3: 注册路径 " + p + " 应出现在 /v3/api-docs");
    }
    for (String p : openApiPaths) {
      assertTrue(registeredPaths.contains(p), "C3: /v3/api-docs 路径 " + p + " 应在 RequestMappingHandlerMapping 注册");
    }

    // C9：openapi 字段由所接入 SpringDoc 决定（框架侧不硬编码版本号）
    String openapi = root.path("openapi").asText();
    assertFalse(openapi.isEmpty(), "C9: openapi 字段应存在");
    assertTrue(openapi.matches("3\\.\\d+(\\.\\d+)?"),
        "C9: openapi 版本号应由 SpringDoc 决定（3.x），而非框架硬编码");
  }

  private static Set<String> toSet(JsonNode pathsNode) {
    Set<String> set = new java.util.HashSet<>();
    if (pathsNode.isObject()) {
      pathsNode.fieldNames().forEachRemaining(set::add);
    }
    return set;
  }
}
