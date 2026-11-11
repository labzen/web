package cn.labzen.web.doc.meta;

import cn.labzen.meta.component.DeclaredComponent;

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
