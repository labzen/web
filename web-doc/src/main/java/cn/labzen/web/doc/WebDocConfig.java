package cn.labzen.web.doc;

import cn.labzen.meta.configuration.annotation.Configured;
import cn.labzen.meta.configuration.annotation.Item;

/**
 * web-doc 在 {@code namespace=web} 下的配置项（复用 labzen 既有配置来源模式）。
 * <p>
 * 允许在 {@code labzen.yml} 中通过 {@code web.doc.*} 覆盖默认值。该接口需在 labzen 配置注册表中登记后，
 * 运行时读取才会生效（见 T3.1）；登记前 {@link WebDocConfiguration} 会安全回退到默认值。
 */
@Configured(namespace = "web")
public interface WebDocConfig {

  @Item(path = "doc.enabled", required = false, defaultValue = "true")
  boolean enabled();

  @Item(path = "doc.mismatch-policy", required = false, defaultValue = "WARN")
  MismatchPolicy mismatchPolicy();

  @Item(path = "doc.merge-policy", required = false, defaultValue = "MERGE_FILL")
  MergePolicy mergePolicy();
}
