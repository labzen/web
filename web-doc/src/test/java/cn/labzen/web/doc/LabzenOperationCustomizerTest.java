package cn.labzen.web.doc;

import cn.labzen.web.api.doc.ApiDocMetadata;
import cn.labzen.web.api.doc.LabzenApiDoc;
import cn.labzen.web.doc.spring.LabzenOperationCustomizer;
import cn.labzen.web.doc.spring.WebDocProperties;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.parameters.Parameter;

import org.junit.jupiter.api.Test;
import org.springframework.web.method.HandlerMethod;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/**
 * {@link LabzenOperationCustomizer} 从 {@link HandlerMethod} 读取元数据，补齐接口描述 / operationId / 参数描述。
 * 不启动 Spring 上下文（{@link HandlerMethod} 可直接构造）。
 */
class LabzenOperationCustomizerTest {

  private final ApiDocMetadataResolver resolver = new ApiDocMetadataResolver();
  private final MetadataRepository repository = new MetadataRepository(resolver, List.of(DocController.class));
  private final WebDocProperties configuration = new WebDocProperties();
  private final WebDocMerger merger = new WebDocMerger();
  private final MismatchPolicyResolver mismatchResolver = new MismatchPolicyResolver();
  private final LabzenOperationCustomizer customizer =
      new LabzenOperationCustomizer(repository, merger, configuration, mismatchResolver);

  @Test
  void fillsDescriptionOperationIdAndParameter() throws Exception {
    DocController bean = new DocController();
    HandlerMethod hm = new HandlerMethod(bean, DocController.class.getMethod("recache", String.class));

    Operation operation = new Operation();
    Parameter q = new Parameter().name("q").in("query");
    operation.setParameters(List.of(q));

    Operation result = customizer.customize(operation, hm);

    assertEquals("查询", result.getDescription());
    assertEquals("recache", result.getOperationId());
    assertEquals("查询条件", result.getParameters().get(0).getDescription());
  }

  @Test
  void returnsOperationUnchangedWhenNoMetadata() throws Exception {
    HandlerMethod hm = new HandlerMethod(new PlainController(), PlainController.class.getMethod("ping"));
    Operation operation = new Operation();
    Operation result = customizer.customize(operation, hm);
    assertNotNull(result);
  }

  // ---- 测试夹具 ----

  @LabzenApiDoc(DocControllerDoc.class)
  static class DocController {
    public String recache(String q) {
      return "";
    }
  }

  static class DocControllerDoc implements ApiDocMetadata {
    public static final int SCHEMA_VERSION = 1;
    public static final String JSON = """
        {
          "schemaVersion": 1,
          "controller": "DocController",
          "description": "",
          "fingerprint": "",
          "operations": [
            {
              "name": "recache",
              "description": "查询",
              "httpMethod": "GET",
              "returnType": "java.lang.String",
              "parameters": [ { "name": "q", "type": "java.lang.String", "description": "查询条件" } ]
            }
          ],
          "schemas": {}
        }
        """;
  }

  static class PlainController {
    public void ping() {
    }
  }
}
