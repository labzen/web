package cn.labzen.web.api.doc;

/**
 * APT 生成的接口文档元数据类的标记接口。
 * <p>
 * 业务模块被 APT 处理后，会为每个需要文档化的 Controller 生成一个实现本接口的类（携带约定的元数据）。
 * web-doc 在运行时通过 {@link LabzenApiDoc} 从 {@code HandlerMethod.getBeanType()} 定位该类的字节码并解析元数据，
 * 再合并进 SpringDoc 生成的 OpenAPI。本接口本身不依赖任何第三方库，保持 web-api 的零运行时负担。
 */
public interface ApiDocMetadata {
}
