package cn.labzen.web.apt.internal.doc;

import java.util.List;
import java.util.Map;

/**
 * APT 文档模型：单个 Controller 的文档元数据。
 * <p>
 * 对应 T2.2 的内部表示，最终由 {@link DocJsonWriter} 序列化为约定 JSON，供运行时 web-doc 模块读取。
 */
public record ControllerDoc(int schemaVersion,
                           String controller,
                           String description,
                           List<OperationDoc> operations,
                           Map<String, SchemaDoc> schemas,
                           String fingerprint) {
}
