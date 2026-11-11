package cn.labzen.web.doc.metadata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 运行时文档模型：枚举取值（枚举常量名 + 描述），与 APT 侧 {@code EnumValueDoc} 契约对齐。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class EnumValueDoc {

  private String value;
  private String description;

  public EnumValueDoc() {
  }

  public EnumValueDoc(String value, String description) {
    this.value = value;
    this.description = description;
  }

  public String getValue() {
    return value;
  }

  public void setValue(String value) {
    this.value = value;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }
}
