package cn.labzen.web.doc.metadata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * 运行时文档模型：字段的校验 / 约束，与 APT 侧 {@code FieldConstraints} 契约对齐。
 * <p>
 * 仅收集显式声明的约束；未声明的字段对应值保持 {@code null}。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class FieldConstraints {

  private Boolean required;
  private Integer minLength;
  private Integer maxLength;
  private Double minimum;
  private Double maximum;
  private String pattern;

  public FieldConstraints() {
  }

  public FieldConstraints(Boolean required, Integer minLength, Integer maxLength,
                          Double minimum, Double maximum, String pattern) {
    this.required = required;
    this.minLength = minLength;
    this.maxLength = maxLength;
    this.minimum = minimum;
    this.maximum = maximum;
    this.pattern = pattern;
  }

  public Boolean getRequired() {
    return required;
  }

  public void setRequired(Boolean required) {
    this.required = required;
  }

  public Integer getMinLength() {
    return minLength;
  }

  public void setMinLength(Integer minLength) {
    this.minLength = minLength;
  }

  public Integer getMaxLength() {
    return maxLength;
  }

  public void setMaxLength(Integer maxLength) {
    this.maxLength = maxLength;
  }

  public Double getMinimum() {
    return minimum;
  }

  public void setMinimum(Double minimum) {
    this.minimum = minimum;
  }

  public Double getMaximum() {
    return maximum;
  }

  public void setMaximum(Double maximum) {
    this.maximum = maximum;
  }

  public String getPattern() {
    return pattern;
  }

  public void setPattern(String pattern) {
    this.pattern = pattern;
  }
}
