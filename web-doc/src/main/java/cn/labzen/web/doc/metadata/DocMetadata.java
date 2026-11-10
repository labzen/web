package cn.labzen.web.doc.metadata;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 单个 Controller 的 APT 文档元数据运行时模型（对应 {@code web-processor} 生成、{@code DocJsonWriter} 序列化的约定 JSON）。
 * <p>
 * 字段名与 APT 输出契约严格对齐（I7：APT 产物与运行时解析器之间的隐式契约）：
 * {@code schemaVersion}/{@code controller}/{@code description}/{@code fingerprint}/{@code operations[]}/{@code schemas{}}，
 * 其中 {@code schemas} 是以类型全限定名为 key 的 JSON 对象。
 * <p>
 * {@code schemaVersion} 与 {@link SchemaVersion#CURRENT} 的比对由 {@link cn.labzen.web.doc.ApiDocMetadataResolver} 完成；
 * 此处仅承载数据。
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class DocMetadata {

  private int schemaVersion = SchemaVersion.CURRENT;
  private String controller;
  private String description;
  private String fingerprint;
  private List<OperationDoc> operations = new ArrayList<>();
  private Map<String, SchemaDoc> schemas = new LinkedHashMap<>();

  public DocMetadata() {
  }

  public int getSchemaVersion() {
    return schemaVersion;
  }

  public void setSchemaVersion(int schemaVersion) {
    this.schemaVersion = schemaVersion;
  }

  public String getController() {
    return controller;
  }

  public void setController(String controller) {
    this.controller = controller;
  }

  public String getDescription() {
    return description;
  }

  public void setDescription(String description) {
    this.description = description;
  }

  public String getFingerprint() {
    return fingerprint;
  }

  public void setFingerprint(String fingerprint) {
    this.fingerprint = fingerprint;
  }

  public List<OperationDoc> getOperations() {
    return operations;
  }

  public void setOperations(List<OperationDoc> operations) {
    this.operations = operations;
  }

  public Map<String, SchemaDoc> getSchemas() {
    return schemas;
  }

  public void setSchemas(Map<String, SchemaDoc> schemas) {
    this.schemas = schemas;
  }
}
