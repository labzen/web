package cn.labzen.web.apt.internal.doc;

import java.util.List;

/**
 * APT 文档模型：单个接口的文档元数据。
 */
public record OperationDoc(String name,
                          String summary,
                          String description,
                          String httpMethod,
                          String returnType,
                          List<FieldDoc> parameters) {
}
