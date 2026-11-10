package cn.labzen.web.doc;

import cn.labzen.web.api.doc.ApiDocMetadata;
import cn.labzen.web.api.doc.LabzenApiDoc;
import cn.labzen.web.doc.metadata.DocMetadata;
import cn.labzen.web.doc.metadata.FieldDoc;
import cn.labzen.web.doc.metadata.OperationDoc;
import cn.labzen.web.doc.metadata.SchemaDoc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * T3.1 代码级验证：{@link ApiDocMetadataResolver} 读取 {@code @LabzenApiDoc} → 解析 APT 元数据 JSON → 版本校验 → 缓存。
 * <p>
 * 不启动 Spring 上下文（规避 labzen-logger 初始化的环境阻塞，见 api-doc-gotchas），纯反射 + Jackson 验证。
 */
class ApiDocMetadataResolverTest {

  private final ApiDocMetadataResolver resolver = new ApiDocMetadataResolver();

  @Test
  void shouldResolveControllerMetadataFromAnnotation() {
    DocMetadata meta = resolver.resolve(SampleMenuController.class);
    assertNotNull(meta, "带 @LabzenApiDoc 的控制器应解析出元数据");
    assertEquals("SampleMenuController", meta.getController());
    assertEquals("示例菜单控制器", meta.getDescription());
    assertEquals(1, meta.getOperations().size());

    OperationDoc op = meta.getOperations().get(0);
    assertEquals("recache", op.getName());
    assertEquals("这里定义了一个快速入口", op.getDescription());
    assertEquals("GET", op.getHttpMethod());
    assertEquals(1, op.getParameters().size());
    assertEquals("resource", op.getParameters().get(0).getName());

    assertEquals(1, meta.getSchemas().size());
    SchemaDoc schema = meta.getSchemas().get("cn.labzen.web.apt.service.MenuDto");
    assertNotNull(schema, "schemas 应以类型全限定名为 key（JSON 对象）");
    assertEquals("菜单DTO", schema.getDescription());
    assertEquals(2, schema.getFields().size());
    FieldDoc idField = schema.getFields().get(0);
    assertEquals("id", idField.getName());
    assertEquals("主键", idField.getDescription());
  }

  @Test
  void shouldReturnNullWhenMetadataVersionUnsupported() {
    DocMetadata meta = resolver.resolve(UnsupportedVersionController.class);
    assertNull(meta, "元数据版本高于当前支持版本应拒绝合并");
  }

  @Test
  void shouldReturnNullWhenNoAnnotation() {
    DocMetadata meta = resolver.resolve(PlainController.class);
    assertNull(meta, "无 @LabzenApiDoc 的控制器应降级为 null");
  }

  @Test
  void shouldCacheByControllerClass() {
    DocMetadata first = resolver.resolve(SampleMenuController.class);
    DocMetadata second = resolver.resolve(SampleMenuController.class);
    assertSame(first, second, "同一控制器类应命中缓存，返回同一实例");
  }

  // ---- 测试夹具：APT 生成的元数据类 + 带注解的控制器类（不依赖 web-processor 运行期） ----

  @LabzenApiDoc(SampleMenuControllerDoc.class)
  static class SampleMenuController {
  }

  static class SampleMenuControllerDoc implements ApiDocMetadata {
    public static final int SCHEMA_VERSION = 1;
    public static final String JSON = """
        {
          "schemaVersion": 1,
          "controller": "SampleMenuController",
          "description": "示例菜单控制器",
          "fingerprint": "fp-sample-1",
          "operations": [
            {
              "name": "recache",
              "description": "这里定义了一个快速入口",
              "httpMethod": "GET",
              "returnType": "cn.labzen.web.dto.Result<java.util.List<MenuDto>>",
              "parameters": [
                { "name": "resource", "type": "MenuDto", "description": "查询条件" }
              ]
            }
          ],
          "schemas": {
            "cn.labzen.web.apt.service.MenuDto": {
              "type": "cn.labzen.web.apt.service.MenuDto",
              "description": "菜单DTO",
              "fields": [
                { "name": "id", "type": "java.lang.Long", "description": "主键" },
                { "name": "name", "type": "java.lang.String", "description": "名称" }
              ]
            }
          }
        }
        """;
  }

  @LabzenApiDoc(UnsupportedVersionDoc.class)
  static class UnsupportedVersionController {
  }

  static class UnsupportedVersionDoc implements ApiDocMetadata {
    public static final int SCHEMA_VERSION = 999;
    public static final String JSON = "{}";
  }

  static class PlainController {
  }
}
