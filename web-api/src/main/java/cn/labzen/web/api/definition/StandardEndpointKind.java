package cn.labzen.web.api.definition;

/**
 * 标准端点类型。
 * <p>
 * 每个取值对应标准 Controller 接口族中的一个固定端点，供文档框架按类型展开默认描述。
 */
public enum StandardEndpointKind {

  /**
   * 创建资源
   */
  CREATE,

  /**
   * 修改资源
   */
  EDIT,

  /**
   * 删除单个资源
   */
  REMOVE,

  /**
   * 批量删除资源
   */
  REMOVES,

  /**
   * 查询单个资源详情
   */
  INFO,

  /**
   * 查询资源列表
   */
  FIND,

  /**
   * 导出资源
   */
  FILE_EXPORT,

  /**
   * 导入资源
   */
  FILE_IMPORT,

  /**
   * 下载导入模板
   */
  FILE_IMPORT_TEMPLATE
}
