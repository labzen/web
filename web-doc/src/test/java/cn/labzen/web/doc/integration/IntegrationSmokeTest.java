package cn.labzen.web.doc.integration;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * T4.1 集成验证：Spring Boot 上下文启动 + web-doc 自动装配 + SpringDoc，
 * 通过 MockMvc 请求 {@code /v3/api-docs}，断言 APT 元数据（含 T2.9 标准接口文档目录文案）已合并进 OpenAPI。
 */
@SpringBootTest
@AutoConfigureMockMvc
class IntegrationSmokeTest {

  @Autowired
  private MockMvc mockMvc;

  @Test
  void apiDocsContainsMergedDocumentation() throws Exception {
    String json = mockMvc.perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

    // T2.9 标准方法文案（find / create）应出现在合并后的 OpenAPI 中
    assertTrue(json.contains("分页查询资源列表"), "标准方法 find 的 summary 应合并进文档");
    assertTrue(json.contains("以资源对象的各字段作为可选过滤条件进行分页查询"), "标准方法 find 的 description 应合并进文档");
    assertTrue(json.contains("创建资源"), "标准方法 create 的 summary 应合并进文档");
    // 自定义方法 Javadoc 描述也应合并
    assertTrue(json.contains("这是一个自定义方法的Javadoc描述"), "自定义方法 demo 的 description 应合并进文档");
    // 请求参数描述（find 的 keyword，验证 Operation 参数级描述合并）
    assertTrue(json.contains("查询关键字（可选过滤）"), "方法的入参描述应合并进文档");
  }
}
