package cn.labzen.web.apt.internal.doc;

/**
 * APT 文档模型：字段（Schema 字段或接口入参）的元数据。
 *
 * @param constraints 字段的校验 / 约束；接口入参通常为 {@code null}
 */
public record FieldDoc(String name,
                      String type,
                      String description,
                      FieldConstraints constraints) {
}
