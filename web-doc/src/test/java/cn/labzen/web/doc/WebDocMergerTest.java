package cn.labzen.web.doc;

import cn.labzen.web.doc.metadata.EnumValueDoc;
import cn.labzen.web.doc.metadata.FieldConstraints;
import cn.labzen.web.doc.metadata.FieldDoc;
import cn.labzen.web.doc.metadata.OperationDoc;
import cn.labzen.web.doc.metadata.SchemaDoc;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Schema;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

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
            new FieldDoc("id", "java.lang.Long", "主键", null),
            new FieldDoc("name", "java.lang.String", "名称", null),
            new FieldDoc("extra", "java.lang.String", "附加字段", null)),
        List.of());
  }

  private SchemaDoc sampleMetadataWithConstraints() {
    return new SchemaDoc("cn.labzen.web.dto.SampleDto", "示例DTO",
        List.of(
            new FieldDoc("name", "java.lang.String", "名称",
                new FieldConstraints(true, 2, 20, null, null, null)),
            new FieldDoc("age", "java.lang.Integer", "年龄",
                new FieldConstraints(null, null, null, 0.0, 150.0, null)),
            new FieldDoc("code", "java.lang.String", "编码",
                new FieldConstraints(null, null, null, null, null, "^[A-Z]{3}$"))),
        List.of());
  }

  private SchemaDoc sampleEnumMetadata() {
    return new SchemaDoc("cn.labzen.web.dto.Status", "状态", List.of(),
        List.of(
            new EnumValueDoc("ENABLED", "启用"),
            new EnumValueDoc("DISABLED", "停用")));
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

  @Test
  @SuppressWarnings("unchecked")
  void mergeFillShouldApplyFieldConstraints() {
    Schema reflected = sampleReflectedSchema();
    Schema<?> result = merger.mergeSchema(reflected, sampleMetadataWithConstraints(), MergePolicy.MERGE_FILL);

    var name = result.getProperties().get("name");
    assertTrue(result.getRequired().contains("name"), "name 应进入父 schema 的 required 列表");
    assertEquals(Boolean.FALSE, name.getNullable());
    assertEquals(Integer.valueOf(2), name.getMinLength());
    assertEquals(Integer.valueOf(20), name.getMaxLength());

    // 反射侧缺失的字段在补回时一并应用约束
    var age = result.getProperties().get("age");
    assertNotNull(age);
    assertEquals(BigDecimal.valueOf(150.0), age.getMaximum());

    var code = result.getProperties().get("code");
    assertNotNull(code);
    assertEquals("^[A-Z]{3}$", code.getPattern());
  }

  @Test
  void mergeFillShouldApplyEnumValues() {
    Schema reflected = new Schema().type("string");
    Schema result = merger.mergeSchema(reflected, sampleEnumMetadata(), MergePolicy.MERGE_FILL);

    assertEquals(List.of("ENABLED", "DISABLED"), result.getEnum());
    assertTrue(result.getDescription().contains("可选值："));
    assertTrue(result.getDescription().contains("启用"));
  }
}
