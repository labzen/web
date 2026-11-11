package cn.labzen.web.doc.metadata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * APT 文档模型中「字段」的运行时表示：既用于接口入参，也用于 Schema 字段。
 * <p>
 * 字段名与 {@code web-processor} 的 {@code DocJsonWriter} 输出 JSON 契约对齐（见 I7：APT 产物与运行时解析器之间的隐式契约）。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class FieldDoc {

  private String name;
  private String type;
  private String description;
  private FieldConstraints constraints;

  public FieldDoc() {
  }

  public FieldDoc(String name, String type, String description) {
    this.name = name;
    this.type = type;
    this.description = description;
  }

  public FieldDoc(String name, String type, String description, FieldConstraints constraints) {
    this.name = name;
    this.type = type;
    this.description = description;
    this.constraints = constraints;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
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

  public FieldConstraints getConstraints() {
    return constraints;
  }

  public void setConstraints(FieldConstraints constraints) {
    this.constraints = constraints;
  }
}
