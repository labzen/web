package cn.labzen.web.doc;

import cn.labzen.web.doc.metadata.FieldDoc;
import cn.labzen.web.doc.metadata.OperationDoc;
import cn.labzen.web.doc.metadata.SchemaDoc;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Schema;

import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

/**
 * T3.3 代码级验证：{@link WebDocMerger} 按 {@link MergePolicy} 把 APT 元数据描述补齐进 Swagger 模型。
 * 使用 Swagger 模型对象直接构造，不启动 Spring 上下文。
 */
class WebDocMergerTest {

  private final WebDocMerger merger = new WebDocMerger();

  private Schema sampleReflectedSchema() {
    Schema id = new Schema().type("integer").description(null);
    Schema name = new Schema().type("string").description("反射名");
    Map<String, Schema> props = new LinkedHashMap<>();
    props.put("id", id);
    props.put("name", name);
    return new Schema().type("object").properties(props);
  }

  private SchemaDoc sampleMetadata() {
    return new SchemaDoc("cn.labzen.web.dto.SampleDto", "示例DTO",
        List.of(
            new FieldDoc("id", "java.lang.Long", "主键"),
            new FieldDoc("name", "java.lang.String", "名称"),
            new FieldDoc("extra", "java.lang.String", "附加字段")));
  }

  private static String descOf(Schema schema, String field) {
    Map<String, Schema> props = schema.getProperties();
    return props == null ? null : props.get(field).getDescription();
  }

  private static String typeOf(Schema schema, String field) {
    Map<String, Schema> props = schema.getProperties();
    return props == null ? null : props.get(field).getType();
  }

  @Test
  void mergeFillShouldFillMissingDescriptionsAndAddMissingFields() {
    Schema reflected = sampleReflectedSchema();
    Schema result = merger.mergeSchema(reflected, sampleMetadata(), MergePolicy.MERGE_FILL);

    assertEquals("主键", descOf(result, "id"), "id 缺失描述应被元数据补齐");
    assertEquals("反射名", descOf(result, "name"), "name 已有描述不被覆盖");
    assertNotNull(result.getProperties().get("extra"), "元数据声明但反射缺失的字段应被补回");
    assertEquals("附加字段", descOf(result, "extra"));
    assertEquals("string", typeOf(result, "extra"));
  }

  @Test
  void metadataOnlyShouldOverrideExistingDescriptions() {
    Schema reflected = sampleReflectedSchema();
    Schema result = merger.mergeSchema(reflected, sampleMetadata(), MergePolicy.METADATA_ONLY);

    assertEquals("名称", descOf(result, "name"), "METADATA_ONLY 应覆盖已有描述");
    assertEquals("主键", descOf(result, "id"));
  }

  @Test
  void reflectionOnlyShouldReturnReflectedUnchanged() {
    Schema reflected = sampleReflectedSchema();
    Schema result = merger.mergeSchema(reflected, sampleMetadata(), MergePolicy.REFLECTION_ONLY);

    assertSame(reflected, result);
    assertNull(result.getProperties().get("extra"), "REFLECTION_ONLY 不补回缺失字段");
  }

  @Test
  void nullMetadataShouldReturnReflected() {
    Schema reflected = sampleReflectedSchema();
    assertSame(reflected, merger.mergeSchema(reflected, null, MergePolicy.MERGE_FILL));
  }

  @Test
  void mergeOperationShouldFillDescriptionAndOperationId() {
    Operation reflected = new Operation();
    OperationDoc meta = new OperationDoc("list", "", "查询列表", "GET",
        "cn.labzen.web.dto.Page", List.of());

    Operation result = merger.mergeOperation(reflected, meta, MergePolicy.MERGE_FILL);
    assertEquals("查询列表", result.getDescription());
    assertEquals("list", result.getOperationId());
  }

  @Test
  void mergeOperationShouldFillSummaryWhenMetadataProvidesIt() {
    Operation reflected = new Operation();
    OperationDoc meta = new OperationDoc("list", "分页查询资源列表", "查询列表", "GET",
        "cn.labzen.web.dto.Page", List.of());

    Operation result = merger.mergeOperation(reflected, meta, MergePolicy.MERGE_FILL);
    assertEquals("分页查询资源列表", result.getSummary());
    assertEquals("查询列表", result.getDescription());
  }

  @Test
  void mergeOperationReflectionOnlyShouldReturnReflected() {
    Operation reflected = new Operation();
    assertSame(reflected, merger.mergeOperation(reflected, null, MergePolicy.REFLECTION_ONLY));
  }
}
