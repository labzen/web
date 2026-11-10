package cn.labzen.web.doc;

/**
 * APT 元数据与运行期 SpringDoc 反射结果在 {@code structureFingerprint} 比对不通过时的处理策略。
 */
public enum MismatchPolicy {

  /**
   * 默认。fingerprint 不匹配时仍继续合并，具体以 {@link MergePolicy} 决定采用哪一侧。
   */
  WARN,

  /**
   * 直接以 APT 元数据为准，忽略反射侧。
   */
  METADATA,

  /**
   * 回退到 SpringDoc 纯反射结果，忽略 APT 元数据。
   */
  FALLBACK
}
