package cn.labzen.web.doc.metadata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * APT 文档模型中「单个 DTO / 复杂类型」的 Schema 运行时表示。
 * <p>
 * 字段名与 {@code web-processor} 的 {@code DocJsonWriter} 输出 JSON 契约对齐；{@code fields} 为该类型闭合范围内声明的业务字段。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class SchemaDoc {

  private String type;
  private String description;
  private List<FieldDoc> fields = new ArrayList<>();
  private List<EnumValueDoc> enumValues = new ArrayList<>();

  public SchemaDoc() {
  }

  public SchemaDoc(String type, String description, List<FieldDoc> fields) {
    this.type = type;
    this.description = description;
    this.fields = fields;
  }

  public SchemaDoc(String type, String description, List<FieldDoc> fields, List<EnumValueDoc> enumValues) {
    this.type = type;
    this.description = description;
    this.fields = fields;
    this.enumValues = enumValues;
  }

  public String getType() {
    return type;
  }

  public void setType(String type) {
    this.type = type;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public List<FieldDoc> getFields() {
    return fields;
  }

  public void setFields(List<FieldDoc> fields) {
    this.fields = fields;
  }

  public List<EnumValueDoc> getEnumValues() {
    return enumValues;
  }

  public void setEnumValues(List<EnumValueDoc> enumValues) {
    this.enumValues = enumValues;
  }
}
