package cn.labzen.web.doc.metadata;

/**
 * 元数据 schemaVersion 契约（T1.4 骨架；完整元数据模型在 T2 定义）。
 * <p>
 * APT 生成的元数据带一个 {@code schemaVersion}；web-doc 按本契约判断兼容性，避免 web-doc 与 APT
 * 版本错配时静默产出错误文档。规则：相等=直接采用；元数据版本更高=本版本 web-doc 不支持（拒绝并提示升级）；
 * 元数据版本更低=向后兼容（按旧结构解析并打告警）。
 */
public final class SchemaVersion {

  /** 当前 web-doc 支持的元数据 schemaVersion。 */
  public static final int CURRENT = 1;

  public enum Compatibility {
    /** 版本相等，直接采用。 */
    COMPATIBLE,
    /** 元数据版本高于当前 web-doc，不支持。 */
    UNSUPPORTED,
    /** 元数据版本低于当前 web-doc，向后兼容。 */
    LEGACY
  }

  private SchemaVersion() {
  }

  public static Compatibility compatibility(int metadataVersion) {
    if (metadataVersion == CURRENT) {
      return Compatibility.COMPATIBLE;
    }
    if (metadataVersion > CURRENT) {
      return Compatibility.UNSUPPORTED;
    }
    return Compatibility.LEGACY;
  }
}
