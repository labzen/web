package cn.labzen.web.doc;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * T3.2 代码级验证：{@link MismatchPolicyResolver} 在指纹不匹配时按策略裁决实际合并方式。
 */
class MismatchPolicyResolverTest {

  private final MismatchPolicyResolver resolver = new MismatchPolicyResolver();

  @Test
  void matchedShouldUseConfiguredMergePolicy() {
    assertEquals(MergePolicy.MERGE_FILL,
        resolver.resolve(true, MismatchPolicy.WARN, MergePolicy.MERGE_FILL));
    assertEquals(MergePolicy.METADATA_ONLY,
        resolver.resolve(true, MismatchPolicy.FALLBACK, MergePolicy.METADATA_ONLY));
  }

  @Test
  void warnShouldKeepMergePolicy() {
    assertEquals(MergePolicy.MERGE_FILL,
        resolver.resolve(false, MismatchPolicy.WARN, MergePolicy.MERGE_FILL));
  }

  @Test
  void metadataShouldForceMetadataOnly() {
    assertEquals(MergePolicy.METADATA_ONLY,
        resolver.resolve(false, MismatchPolicy.METADATA, MergePolicy.MERGE_FILL));
  }

  @Test
  void fallbackShouldForceReflectionOnly() {
    assertEquals(MergePolicy.REFLECTION_ONLY,
        resolver.resolve(false, MismatchPolicy.FALLBACK, MergePolicy.MERGE_FILL));
  }
}
