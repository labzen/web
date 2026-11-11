package cn.labzen.web.doc.meta;

import cn.labzen.meta.configuration.annotation.Configured;
import cn.labzen.meta.configuration.annotation.Item;
import cn.labzen.web.doc.MergePolicy;
import cn.labzen.web.doc.MismatchPolicy;

/**
 * web-doc 在 {@code namespace=web} 下的配置项。
 * <p>
 * 允许在 {@code labzen.yml} 中通过 {@code web.doc.*} 覆盖默认值。本接口由 {@link WebDocMeta}
 * 声明的包路径纳入 labzen 配置注册表扫描；配置注册表未初始化时，web-doc 的配置持有类回退到默认值。
 */
@Configured(namespace = "web")
public interface WebDocConfiguration {

  /**
   * 是否启用 web-doc 合并，默认 true。
   */
  @Item(path = "doc.enabled", required = false, defaultValue = "true")
  boolean enabled();

  /**
   * 结构指纹不匹配时的处理策略，默认 WARN。
   */
  @Item(path = "doc.mismatch-policy", required = false, defaultValue = "WARN")
  MismatchPolicy mismatchPolicy();

  /**
   * 元数据与反射结果的合并策略，默认 MERGE_FILL。
   */
  @Item(path = "doc.merge-policy", required = false, defaultValue = "MERGE_FILL")
  MergePolicy mergePolicy();
}
