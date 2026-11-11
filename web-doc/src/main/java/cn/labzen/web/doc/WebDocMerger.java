package cn.labzen.web.doc;

import cn.labzen.web.doc.metadata.EnumValueDoc;
import cn.labzen.web.doc.metadata.FieldConstraints;
import cn.labzen.web.doc.metadata.FieldDoc;
import cn.labzen.web.doc.metadata.OperationDoc;
import cn.labzen.web.doc.metadata.SchemaDoc;

import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.parameters.Parameter;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * APT 文档元数据与 SpringDoc 反射结果的合并引擎（T3.3）。
 * <p>
 * 按 {@link MergePolicy} 把元数据中的描述 / 字段释义补齐进 Swagger 模型，规则与基线文档 §1.7 一致：
 * <ul>
 *   <li>{@link MergePolicy#MERGE_FILL}：以反射侧为基底，元数据补齐反射侧缺失的 {@code description}；
 *        元数据声明了但反射侧缺失的字段（如 APT 可见而 Jackson 因 {@code @JsonIgnore} 等未暴露的字段）补回；</li>
 *   <li>{@link MergePolicy#METADATA_ONLY}：完全以元数据重建描述（反射侧仅作为类型/序列化名兜底）；</li>
 *   <li>{@link MergePolicy#REFLECTION_ONLY}：原样返回反射侧，等价于不启用本模块。</li>
 * </ul>
 * 枚举释义 / 校验 / 约束的字段当前元数据模型尚未承载，留待 T3.3 后续细化（见 {@code SchemaDoc}）。
 */
public class WebDocMerger {

  /**
   * 按策略合并单个 Schema（DTO / 复杂类型）。
   *
   * @param reflected  SpringDoc 反射解析出的 Schema（基底，可能被改写）
   * @param metadata   对应的 APT 元数据（可为 null）
   * @param policy     实际生效的合并策略
   * @return 合并后的 Schema
   */
  public Schema mergeSchema(Schema reflected, SchemaDoc metadata, MergePolicy policy) {
    if (reflected == null) {
      return null;
    }
    if (policy == MergePolicy.REFLECTION_ONLY || metadata == null) {
      return reflected;
    }
    if (policy == MergePolicy.METADATA_ONLY) {
      if (isNotBlank(metadata.getDescription())) {
        reflected.setDescription(metadata.getDescription());
      }
      applyMetadataFields(reflected, metadata.getFields(), true);
    } else {
      // MERGE_FILL
      if (isBlank(reflected.getDescription()) && isNotBlank(metadata.getDescription())) {
        reflected.setDescription(metadata.getDescription());
      }
      applyMetadataFields(reflected, metadata.getFields(), false);
    }
    applyEnumValues(reflected, metadata);
    return reflected;
  }

  private void applyMetadataFields(Schema reflected, List<FieldDoc> fields, boolean force) {
    if (fields == null || fields.isEmpty()) {
      return;
    }
    Map<String, Schema> properties = reflected.getProperties();
    if (properties == null) {
      properties = new java.util.LinkedHashMap<>();
      reflected.setProperties(properties);
    }
    for (FieldDoc fd : fields) {
      Schema prop = properties.get(fd.getName());
      if (prop != null) {
        if (force || isBlank(prop.getDescription())) {
          if (isNotBlank(fd.getDescription())) {
            prop.setDescription(fd.getDescription());
          }
        }
        applyFieldConstraints(reflected, prop, fd);
      } else {
        // 元数据声明但反射侧缺失：补回（携带描述、约束与基础类型）
        Schema added = new Schema();
        added.setType(toOasType(fd.getType()));
        added.setDescription(fd.getDescription());
        applyFieldConstraints(reflected, added, fd);
        properties.put(fd.getName(), added);
      }
    }
  }

  private static void applyFieldConstraints(Schema reflected, Schema prop, FieldDoc fd) {
    FieldConstraints c = fd.getConstraints();
    if (c == null) {
      return;
    }
    if (Boolean.TRUE.equals(c.getRequired())) {
      reflected.addRequiredItem(fd.getName());
      prop.setNullable(false);
    }
    if (c.getMinLength() != null) {
      prop.setMinLength(c.getMinLength());
    }
    if (c.getMaxLength() != null) {
      prop.setMaxLength(c.getMaxLength());
    }
    if (c.getMinimum() != null) {
      prop.setMinimum(BigDecimal.valueOf(c.getMinimum()));
    }
    if (c.getMaximum() != null) {
      prop.setMaximum(BigDecimal.valueOf(c.getMaximum()));
    }
    if (isNotBlank(c.getPattern())) {
      prop.setPattern(c.getPattern());
    }
  }

  private static void applyEnumValues(Schema reflected, SchemaDoc metadata) {
    List<EnumValueDoc> enumValues = metadata.getEnumValues();
    if (enumValues == null || enumValues.isEmpty()) {
      return;
    }
    List<Object> values = new java.util.ArrayList<>();
    StringBuilder desc = new StringBuilder();
    for (EnumValueDoc ev : enumValues) {
      values.add(ev.getValue());
      if (isNotBlank(ev.getDescription())) {
        if (desc.length() > 0) {
          desc.append("；");
        }
        desc.append(ev.getValue()).append("：").append(ev.getDescription());
      }
    }
    reflected.setEnum(values);
    if (desc.length() > 0) {
      String base = reflected.getDescription();
      reflected.setDescription((isNotBlank(base) ? base + " " : "") + "可选值：" + desc);
    }
  }

  /**
   * 按策略合并单个 Operation（接口方法）。
   *
   * @param reflected  SpringDoc 反射解析出的 Operation（基底，可能被改写）
   * @param metadata   对应的 APT 元数据（可为 null）
   * @param policy     实际生效的合并策略
   * @return 合并后的 Operation
   */
  public Operation mergeOperation(Operation reflected, OperationDoc metadata, MergePolicy policy) {
    if (reflected == null) {
      return null;
    }
    if (policy == MergePolicy.REFLECTION_ONLY || metadata == null) {
      return reflected;
    }
    if (policy == MergePolicy.METADATA_ONLY) {
      if (isNotBlank(metadata.getDescription())) {
        reflected.setDescription(metadata.getDescription());
      }
      if (isNotBlank(metadata.getSummary())) {
        reflected.setSummary(metadata.getSummary());
      }
      if (isBlank(reflected.getOperationId()) && isNotBlank(metadata.getName())) {
        reflected.setOperationId(metadata.getName());
      }
      fillParameterDescriptions(reflected, metadata);
      return reflected;
    }
    // MERGE_FILL
    if (isBlank(reflected.getDescription()) && isNotBlank(metadata.getDescription())) {
      reflected.setDescription(metadata.getDescription());
    }
    if (isBlank(reflected.getSummary()) && isNotBlank(metadata.getSummary())) {
      reflected.setSummary(metadata.getSummary());
    }
    if (isBlank(reflected.getOperationId()) && isNotBlank(metadata.getName())) {
      reflected.setOperationId(metadata.getName());
    }
    fillParameterDescriptions(reflected, metadata);
    return reflected;
  }

  private void fillParameterDescriptions(Operation reflected, OperationDoc metadata) {
    if (metadata.getParameters() == null || reflected.getParameters() == null) {
      return;
    }
    for (Parameter parameter : reflected.getParameters()) {
      if (parameter.getName() == null) {
        continue;
      }
      metadata.getParameters().stream()
          .filter(f -> f.getName().equals(parameter.getName()))
          .findFirst()
          .ifPresent(field -> {
            if (isBlank(parameter.getDescription()) && isNotBlank(field.getDescription())) {
              parameter.setDescription(field.getDescription());
            }
          });
    }
  }

  private static boolean isBlank(String s) {
    return s == null || s.isBlank();
  }

  private static boolean isNotBlank(String s) {
    return s != null && !s.isBlank();
  }

  /**
   * 将 Java 类型名映射到 OpenAPI 基础 type（用于补回的字段）。泛型与容器类型仅取原始类名粗略映射。
   */
  private static String toOasType(String javaType) {
    if (javaType == null) {
      return "string";
    }
    String t = javaType;
    int lt = t.indexOf('<');
    if (lt >= 0) {
      t = t.substring(0, lt);
    }
    return switch (t) {
      case "int", "long", "short", "byte",
           "java.lang.Integer", "java.lang.Long", "java.lang.Short", "java.lang.Byte" -> "integer";
      case "float", "double", "java.lang.Float", "java.lang.Double" -> "number";
      case "boolean", "java.lang.Boolean" -> "boolean";
      case "char", "java.lang.Character",
           "java.lang.String", "java.util.UUID", "java.util.Date",
           "java.time.LocalDate", "java.time.LocalDateTime", "java.time.LocalTime",
           "java.time.OffsetDateTime", "java.time.ZonedDateTime", "java.time.Instant" -> "string";
      case "java.util.List", "java.util.Set", "java.util.Collection" -> "array";
      case "java.util.Map" -> "object";
      default -> "object";
    };
  }
}
