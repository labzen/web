package cn.labzen.web.apt.internal.doc;

import java.util.List;

/**
 * APT 文档模型：单个 DTO / 复杂类型的 Schema 元数据。
 */
public record SchemaDoc(String type,
                        String description,
                        List<FieldDoc> fields) {
}
