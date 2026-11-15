package cn.labzen.web.doc;

import cn.labzen.web.api.annotation.StandardEndpoint;
import cn.labzen.web.api.definition.StandardEndpointKind;
import cn.labzen.web.api.response.result.Result;
import cn.labzen.web.doc.spring.StandardEndpointOperationCustomizer;
import io.swagger.v3.oas.models.Operation;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.core.Ordered;
import org.springframework.web.method.HandlerMethod;

/**
 * 标准端点文档定制器测试。
 */
class StandardEndpointOperationCustomizerTest {

  private final StandardEndpointOperationCustomizer customizer = new StandardEndpointOperationCustomizer();

  @Test
  void fillsDocumentFromStandardEndpointMarker() throws Exception {
    HandlerMethod handlerMethod = new HandlerMethod(new StandardControllerFixture(),
                                                    StandardControllerFixture.class.getMethod("info", Long.class));

    Operation result = customizer.customize(new Operation(), handlerMethod);

    Assertions.assertEquals("查询资源详情", result.getSummary());
    Assertions.assertEquals("查询成功", result.getResponses().get("200").getDescription());
  }

  @Test
  void keepsOperationWhenEndpointIsNotStandard() throws Exception {
    HandlerMethod handlerMethod = new HandlerMethod(new StandardControllerFixture(),
                                                    StandardControllerFixture.class.getMethod("custom"));

    Operation operation = new Operation();
    Operation result = customizer.customize(operation, handlerMethod);

    Assertions.assertSame(operation, result);
    Assertions.assertNull(result.getSummary());
  }

  @Test
  void runsAfterEnvelopeCustomizer() {
    Assertions.assertTrue(customizer.getOrder() > Ordered.LOWEST_PRECEDENCE - 10,
                          "需在补齐响应信封的定制器之后执行");
  }

  @SuppressWarnings("unused")
  static class StandardControllerFixture {

    @StandardEndpoint(StandardEndpointKind.INFO)
    public Result info(Long id) {
      return null;
    }

    public Result custom() {
      return null;
    }
  }
}
