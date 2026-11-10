package cn.labzen.web.apt.internal.doc;

/**
 * APT 文档模型：字段（Schema 字段或接口入参）的元数据。
 */
public record FieldDoc(String name,
                      String type,
                      String description) {
}
