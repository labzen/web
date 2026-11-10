package cn.labzen.web.doc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * C4 验证：{@link MismatchPolicy} 各取值（WARN / METADATA / FALLBACK）在指纹匹配 / 不匹配时，
 * 由 {@link MismatchPolicyResolver} 裁决出符合基线 §5 定义的合并策略。
 */
class MismatchPolicyResolverTest {

  private final MismatchPolicyResolver resolver = new MismatchPolicyResolver();

  @Test
  void matchedReturnsConfiguredMergePolicy() {
    assertEquals(MergePolicy.MERGE_FILL,
        resolver.resolve(true, MismatchPolicy.WARN, MergePolicy.MERGE_FILL));
    assertEquals(MergePolicy.METADATA_ONLY,
        resolver.resolve(true, MismatchPolicy.METADATA, MergePolicy.METADATA_ONLY));
    assertEquals(MergePolicy.REFLECTION_ONLY,
        resolver.resolve(true, MismatchPolicy.FALLBACK, MergePolicy.REFLECTION_ONLY));
  }

  @Test
  void warnMismatchKeepsMergePolicy() {
    assertEquals(MergePolicy.MERGE_FILL,
        resolver.resolve(false, MismatchPolicy.WARN, MergePolicy.MERGE_FILL));
    assertEquals(MergePolicy.METADATA_ONLY,
        resolver.resolve(false, MismatchPolicy.WARN, MergePolicy.METADATA_ONLY));
  }

  @Test
  void metadataMismatchForcesMetadataOnly() {
    assertEquals(MergePolicy.METADATA_ONLY,
        resolver.resolve(false, MismatchPolicy.METADATA, MergePolicy.MERGE_FILL),
        "C4: mismatch-policy=METADATA 应强制以元数据为准");
  }

  @Test
  void fallbackMismatchForcesReflectionOnly() {
    assertEquals(MergePolicy.REFLECTION_ONLY,
        resolver.resolve(false, MismatchPolicy.FALLBACK, MergePolicy.MERGE_FILL),
        "C4: mismatch-policy=FALLBACK 应回退纯反射");
  }
}
