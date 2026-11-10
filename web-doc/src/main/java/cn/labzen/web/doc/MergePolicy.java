package cn.labzen.web.doc;

/**
 * APT 元数据与运行期 SpringDoc 反射结果的合并策略。
 */
public enum MergePolicy {

  /**
   * 默认。以 APT 元数据为基准，用 SpringDoc 反射结果补全元数据中的缺失字段（如未标注的字段描述由反射补齐）。
   */
  MERGE_FILL,

  /**
   * 完全采用 APT 元数据，不参考反射结果。
   */
  METADATA_ONLY,

  /**
   * 完全采用 SpringDoc 反射结果，忽略 APT 元数据（等价于不启用本模块）。
   */
  REFLECTION_ONLY
}
