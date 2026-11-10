package cn.labzen.web.doc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 结构指纹不匹配时的策略裁决（T3.2）。
 * <p>
 * 当运行时反射出的 Controller 结构与 APT 文档元数据不一致（多为「改了代码但未用 APT 重新编译」）时，
 * 由 {@link MismatchPolicy} 决定如何取舍合并结果：
 * <ul>
 *   <li>{@link MismatchPolicy#WARN}：继续按既定 {@link MergePolicy} 合并，仅打印告警；</li>
 *   <li>{@link MismatchPolicy#METADATA}：强制以 APT 元数据为准（忽略反射侧）；</li>
 *   <li>{@link MismatchPolicy#FALLBACK}：回退到 SpringDoc 纯反射结果（忽略元数据）。</li>
 * </ul>
 */
public class MismatchPolicyResolver {

  private static final Logger log = LoggerFactory.getLogger(MismatchPolicyResolver.class);

  /**
   * 根据指纹是否匹配，裁决本次合并实际采用的策略。
   *
   * @param fingerprintMatched 运行时结构与 APT 元数据指纹是否一致
   * @param mismatchPolicy     指纹不匹配时的处理策略（来自 {@code web.doc.mismatch-policy}）
   * @param mergePolicy        常规合并策略（来自 {@code web.doc.merge-policy}）
   * @return 本次合并实际生效的策略
   */
  public MergePolicy resolve(boolean fingerprintMatched, MismatchPolicy mismatchPolicy, MergePolicy mergePolicy) {
    if (fingerprintMatched) {
      return mergePolicy;
    }
    return switch (mismatchPolicy) {
      case WARN -> {
        log.warn("APT 文档元数据与运行时结构指纹不一致，继续合并（mismatch-policy=WARN）");
        yield mergePolicy;
      }
      case METADATA -> {
        log.warn("APT 文档元数据与运行时结构指纹不一致，强制以元数据为准（mismatch-policy=METADATA）");
        yield MergePolicy.METADATA_ONLY;
      }
      case FALLBACK -> {
        log.warn("APT 文档元数据与运行时结构指纹不一致，回退纯反射（mismatch-policy=FALLBACK）");
        yield MergePolicy.REFLECTION_ONLY;
      }
    };
  }
}
