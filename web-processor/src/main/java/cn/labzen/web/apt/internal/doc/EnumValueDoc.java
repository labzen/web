package cn.labzen.web.apt.internal.doc;

/**
 * APT 文档模型：枚举取值（枚举常量名 + 其 Javadoc 描述），用于把枚举释义写入文档。
 */
public record EnumValueDoc(String value, String description) {
}
