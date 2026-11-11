package cn.labzen.web.doc.realapi;

import java.math.BigDecimal;

/**
 * 商品（真实结构 DTO）：字段中文释义由 APT 元数据承载，此处仅保留结构供反射解析。
 */
public record Product(
    /** 商品主键 */
    Long id,
    /** 商品名称 */
    String name,
    /** 商品状态：上架 / 下架 */
    Status status,
    /** 单价（单位：分） */
    BigDecimal price) {

  /** 商品状态枚举 */
  public enum Status {
    /** 上架在售 */
    ON_SALE,
    /** 已下架 */
    OFF_SHELF
  }
}
