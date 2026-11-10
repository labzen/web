package cn.labzen.web.doc;

import cn.labzen.web.api.doc.ApiDocMetadata;
import cn.labzen.web.api.doc.LabzenApiDoc;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * T3.4 代码级验证：{@link MetadataRepository} 由 Controller 类集合建立索引（不依赖 Spring 容器）。
 */
class MetadataRepositoryTest {

  @Test
  void indexesMetadataByControllerAndBySchemaType() {
    ApiDocMetadataResolver resolver = new ApiDocMetadataResolver();
    MetadataRepository repository = new MetadataRepository(resolver, List.of(RepoController.class));

    assertNotNull(repository.getMetadata(RepoController.class), "应按 Controller 类索引元数据");
    assertNotNull(repository.getSchema("cn.labzen.web.doc.RepoDto"), "应按类型全限定名索引 Schema");
  }

  @Test
  void findOperationMatchesByMethodName() throws NoSuchMethodException {
    ApiDocMetadataResolver resolver = new ApiDocMetadataResolver();
    MetadataRepository repository = new MetadataRepository(resolver, List.of(RepoController.class));

    cn.labzen.web.doc.metadata.OperationDoc op =
        repository.findOperation(RepoController.class, RepoController.class.getMethod("list"));
    assertNotNull(op, "应按方法名定位 operation");
    assertEquals("查询列表", op.getDescription());
  }

  @Test
  void returnsNullForUnknownController() {
    ApiDocMetadataResolver resolver = new ApiDocMetadataResolver();
    MetadataRepository repository = new MetadataRepository(resolver, List.of(RepoController.class));
    assertNull(repository.getMetadata(PlainController.class));
    assertNull(repository.getSchema("cn.labzen.web.doc.Unknown"));
  }

  // ---- 测试夹具 ----

  @LabzenApiDoc(RepoDoc.class)
  static class RepoController {
    public String list() {
      return "";
    }
  }

  static class RepoDoc implements ApiDocMetadata {
    public static final int SCHEMA_VERSION = 1;
    public static final String JSON = """
        {
          "schemaVersion": 1,
          "controller": "RepoController",
          "description": "",
          "fingerprint": "",
          "operations": [
            { "name": "list", "description": "查询列表", "httpMethod": "GET", "returnType": "java.lang.String", "parameters": [] }
          ],
          "schemas": {
            "cn.labzen.web.doc.RepoDto": {
              "type": "cn.labzen.web.doc.RepoDto",
              "description": "示例DTO",
              "fields": [ { "name": "id", "type": "java.lang.Long", "description": "主键" } ]
            }
          }
        }
        """;
  }

  static class PlainController {
  }
}
