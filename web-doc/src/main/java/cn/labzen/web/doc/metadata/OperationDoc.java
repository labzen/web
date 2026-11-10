package cn.labzen.web.doc.metadata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.List;

/**
 * APT 文档模型中「单个接口方法」的运行时表示。
 * <p>
 * 字段名与 {@code web-processor} 的 {@code DocJsonWriter} 输出 JSON 契约对齐。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class OperationDoc {

  private String name;
  private String summary;
  private String description;
  private String httpMethod;
  private String returnType;
  private List<FieldDoc> parameters = new ArrayList<>();

  public OperationDoc() {
  }

  public OperationDoc(String name, String summary, String description, String httpMethod,
                      String returnType, List<FieldDoc> parameters) {
    this.name = name;
    this.summary = summary;
    this.description = description;
    this.httpMethod = httpMethod;
    this.returnType = returnType;
    this.parameters = parameters;
  }

  public String getName() {
    return name;
  }

  public void setName(String name) {
    this.name = name;
  }

  public String getSummary() {
    return summary;
  }

  public void setSummary(String summary) {
    this.summary = summary;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public String getHttpMethod() {
    return httpMethod;
  }

  public void setHttpMethod(String httpMethod) {
    this.httpMethod = httpMethod;
  }

  public String getReturnType() {
    return returnType;
  }

  public void setReturnType(String returnType) {
    this.returnType = returnType;
  }

  public List<FieldDoc> getParameters() {
    return parameters;
  }

  public void setParameters(List<FieldDoc> parameters) {
    this.parameters = parameters;
  }
}
