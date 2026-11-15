package cn.labzen.web.doc;

import cn.labzen.web.api.definition.StandardEndpointKind;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;

/**
 * 标准端点文档模板合并测试：只填充未声明字段。
 */
class StandardEndpointDocTemplatesTest {

  @Test
  void fillsBlankFields() {
    Operation merged = StandardEndpointDocTemplates.merge(StandardEndpointKind.CREATE, new Operation());

    Assertions.assertEquals("创建资源", merged.getSummary());
    Assertions.assertNotNull(merged.getDescription());
    Assertions.assertEquals("创建成功", merged.getResponses().get("200").getDescription());
  }

  @Test
  void keepsDeclaredFields() {
    Operation operation = new Operation().summary("业务摘要").description("业务说明");
    operation.setResponses(new ApiResponses().addApiResponse("200",
                                                             new ApiResponse().description("业务成功")));

    Operation merged = StandardEndpointDocTemplates.merge(StandardEndpointKind.CREATE, operation);

    Assertions.assertEquals("业务摘要", merged.getSummary());
    Assertions.assertEquals("业务说明", merged.getDescription());
    Assertions.assertEquals("业务成功", merged.getResponses().get("200").getDescription());
  }

  @Test
  void fillsParameterDescriptionByName() {
    Operation operation = new Operation();
    operation.setParameters(List.of(new Parameter().name("id").in("path"),
                                    new Parameter().name("other").in("query")));

    Operation merged = StandardEndpointDocTemplates.merge(StandardEndpointKind.INFO, operation);

    Assertions.assertEquals("资源主键", merged.getParameters().get(0).getDescription());
    Assertions.assertNull(merged.getParameters().get(1).getDescription(), "模板之外的参数不填充");
  }

  @Test
  void keepsDeclaredParameterDescription() {
    Operation operation = new Operation();
    operation.setParameters(List.of(new Parameter().name("ids").in("query").description("业务参数说明")));

    Operation merged = StandardEndpointDocTemplates.merge(StandardEndpointKind.REMOVES, operation);

    Assertions.assertEquals("业务参数说明", merged.getParameters().get(0).getDescription());
  }

  @Test
  void ignoresUnknownKind() {
    Operation operation = new Operation();

    Assertions.assertSame(operation, StandardEndpointDocTemplates.merge(null, operation));
    Assertions.assertNull(StandardEndpointDocTemplates.merge(StandardEndpointKind.INFO, null));
  }
}
