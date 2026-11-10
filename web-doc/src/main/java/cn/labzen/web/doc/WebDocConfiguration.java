package cn.labzen.web.doc;

import cn.labzen.meta.Labzens;

/**
 * web-doc 的解析/合并配置持有类。优先级：{@code labzen.yml} 的 {@code web.doc.*} 覆盖默认值；
 * 当配置接口未在 labzen 注册表中登记（测试或尚未注册场景）时，安全回退到默认值。
 */
public class WebDocConfiguration {

  private final boolean enabled;
  private final MismatchPolicy mismatchPolicy;
  private final MergePolicy mergePolicy;

  public WebDocConfiguration() {
    boolean e = true;
    MismatchPolicy mp = MismatchPolicy.WARN;
    MergePolicy rp = MergePolicy.MERGE_FILL;
    try {
      WebDocConfig config = Labzens.configurationWith(WebDocConfig.class);
      e = config.enabled();
      mp = config.mismatchPolicy();
      rp = config.mergePolicy();
    } catch (IllegalStateException ignored) {
      // 配置注册表未登记 WebDocConfig：使用默认值
    }
    this.enabled = e;
    this.mismatchPolicy = mp;
    this.mergePolicy = rp;
  }

  public boolean isEnabled() {
    return enabled;
  }

  public MismatchPolicy getMismatchPolicy() {
    return mismatchPolicy;
  }

  public MergePolicy getMergePolicy() {
    return mergePolicy;
  }
}
