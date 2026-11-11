package cn.labzen.web.doc.realapi;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 真实业务接入模拟（同源构建）：以真实结构的控制器 + DTO，验证 web-doc 自动装配、定制器与
 * 响应信封（value 承载业务数据）、文件下载（二进制流）在 {@code /v3/api-docs} 的真实呈现。
 * <p>
 * 同时覆盖：
 * <ul>
 *   <li>C1 字段级中文描述 / 枚举释义 / 字段约束端到端出现在 OpenAPI；</li>
 *   <li>C2 响应信封 {@code value} 承载业务数据、文件下载接口呈现为二进制流；</li>
 *   <li>真实业务工程冒烟的等价验证（自动装配 + 定制器 + 真实 Controller 接入）。</li>
 * </ul>
 */
@SpringBootTest(classes = RealApiTestApplication.class)
@AutoConfigureMockMvc
class RealApiIntegrationTest {

  @Autowired
  private MockMvc mockMvc;

  @Test
  void fieldLevelChineseEnumAndConstraintsAppearInApiDocs() throws Exception {
    String docs = mockMvc.perform(get("/v3/api-docs"))
        .andExpect(status().isOk())
        .andReturn().getResponse().getContentAsString();

    // C1：字段级中文描述
    assertThat(docs, containsString("商品名称（2-64 个字符）"));
    assertThat(docs, containsString("单价（单位：分）"));
    // C1：枚举释义
    assertThat(docs, containsString("可选值：ON_SALE：上架；OFF_SHELF：下架"));
    // C2：响应信封以 value 承载业务数据（Result 返回经信封合成呈现 code/message/value）
    assertThat(docs, containsString("\"value\""));
    assertThat(docs, containsString("\"code\""));
    assertThat(docs, containsString("\"message\""));
    // C2：文件下载接口 200 响应为二进制流
    assertThat(docs, containsString("application/octet-stream"));
    assertThat(docs, containsString("\"format\":\"binary\""));
  }
}
