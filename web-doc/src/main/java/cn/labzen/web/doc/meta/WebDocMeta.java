package cn.labzen.web.doc.meta;

import cn.labzen.meta.component.DeclaredComponent;

/**
 * web-doc 的 Labzen 组件声明。
 * <p>
 * 使 {@link WebDocConfiguration} 等 {@code @Configured} 接口被纳入配置注册表扫描，
 * 业务应用无需依赖 web-core 也能读取 {@code labzen.yml} 的 {@code web.doc.*} 覆盖项。
 */
public class WebDocMeta implements DeclaredComponent {

  @Override
  public String mark() {
    return "Labzen-Web-Doc";
  }

  @Override
  public String packageBased() {
    return "cn.labzen.web.doc";
  }

  @Override
  public String description() {
    return "APT 元数据驱动的 OpenAPI 增量合并，与 SpringDoc 共存";
  }
}
