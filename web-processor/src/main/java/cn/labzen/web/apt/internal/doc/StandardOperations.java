package cn.labzen.web.apt.internal.doc;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * T2.9 标准接口文档目录。
 * <p>
 * 覆盖 {@code StandardController} 与 {@code FileController} 的继承方法（开发者通常不注释），
 * 提供专业、详细的标准文档；开发者在定义接口中重声明并写注释时，由 {@link DocumentProcessor} 判定为 override 而让位。
 * <p>
 * 键为方法名（两套模板的方法名互不冲突）。{@code httpMethod} 为规范 HTTP 动词，用于填补 APT 当前对继承方法产出空 httpMethod 的缺口。
 */
public final class StandardOperations {

  private static final String STANDARD_CONTROLLER = "cn.labzen.web.api.controller.StandardController";
  private static final String FILE_CONTROLLER = "cn.labzen.web.api.controller.FileController";

  private record Entry(String httpMethod, String pathFragment, String summary, String description,
                       Map<String, String> paramDocs) {
  }

  private static final Map<String, Entry> CATALOG = buildCatalog();

  private StandardOperations() {
  }

  private static Map<String, Entry> buildCatalog() {
    Map<String, Entry> m = new LinkedHashMap<>();

    m.put("create", new Entry("POST", "", "创建资源",
        "在当前资源集合下创建一个新资源。请求体为资源对象的完整字段表示（JSON 或表单），服务端按资源 Bean 的校验规则校验后持久化，并返回创建结果；违反唯一约束或必填缺失时返回业务异常。",
        Map.of("resource", "待创建的资源对象，字段约束由资源 Bean 的校验注解决定；必填字段缺失或格式非法将触发参数校验异常。")));

    m.put("edit", new Entry("PUT", "{id}", "修改资源",
        "根据资源主键全量更新指定资源。路径参数 id 定位目标资源，请求体为修改后的完整资源对象（全量覆盖语义，未提供的字段按业务规则重置或保留空值）。",
        Map.of("id", "目标资源的主键标识。", "resource", "修改后的完整资源对象。")));

    m.put("remove", new Entry("DELETE", "{id}", "删除资源",
        "根据主键删除单个资源。删除为物理删除或逻辑删除取决于业务配置；目标资源不存在时按约定返回。",
        Map.of("id", "待删除资源的主键标识。")));

    m.put("removes", new Entry("DELETE", "", "批量删除资源",
        "根据主键列表一次性删除多个资源。ids 以逗号分隔，传入空列表或包含非法主键时返回参数校验异常；部分成功部分失败的处理策略由业务决定。",
        Map.of("ids", "待删除资源的主键列表（逗号分隔），至少包含一个合法主键。")));

    m.put("info", new Entry("GET", "{id}", "获取资源详情",
        "根据主键查询单个资源的完整信息，返回资源对象的全部字段；资源不存在时返回 404。",
        Map.of("id", "目标资源的主键标识。")));

    m.put("find", new Entry("GET", "", "分页查询资源列表",
        "以资源对象的各字段作为可选过滤条件进行分页 / 条件查询，返回分页结果（含总条数、总页数等分页元信息）。空字段不参与过滤；分页与排序参数遵循全局分页约定。",
        Map.of("resource", "查询过滤条件容器，其各字段作为可选过滤项；为空字段不参与过滤。")));

    m.put("exports", new Entry("POST", "export-{format}", "导出资源",
        "按指定格式将资源数据导出为文件。format 指定导出格式（如 xlsx、csv），resource 作为导出数据的过滤条件；导出结果以文件流形式返回。",
        Map.of("resource", "导出数据的过滤条件容器。", "format", "导出文件格式标识（例如 xlsx、csv）。")));

    m.put("imports", new Entry("POST", "import", "导入资源",
        "上传文件并将其中数据批量导入系统。文件格式需与系统约定一致，导入过程按业务规则逐条校验，失败记录将在响应中汇总返回。",
        Map.of("file", "待导入的文件（multipart/form-data）。")));

    m.put("importTemplate", new Entry("GET", "import-template", "下载导入模板",
        "获取当前资源导入所需的标准模板文件，便于用户按模板格式填充数据后上传导入。",
        Collections.emptyMap()));

    return Map.copyOf(m);
  }

  /**
   * 判定给定类型全限定名是否为标准控制器模板（{@code StandardController} / {@code FileController}）。
   */
  public static boolean isTemplateType(String qualifiedName) {
    return STANDARD_CONTROLLER.equals(qualifiedName) || FILE_CONTROLLER.equals(qualifiedName);
  }

  public static boolean contains(String methodName) {
    return CATALOG.containsKey(methodName);
  }

  public static String httpMethodOf(String methodName) {
    Entry e = CATALOG.get(methodName);
    return e == null ? "" : e.httpMethod();
  }

  public static String summaryOf(String methodName) {
    Entry e = CATALOG.get(methodName);
    return e == null ? "" : e.summary();
  }

  public static String descriptionOf(String methodName) {
    Entry e = CATALOG.get(methodName);
    return e == null ? "" : e.description();
  }

  public static Map<String, String> paramDocsOf(String methodName) {
    Entry e = CATALOG.get(methodName);
    return e == null ? Collections.emptyMap() : e.paramDocs();
  }

  /** 返回路径片段（当前文档模型未承载路径，预留供调试 / 未来扩展）。 */
  public static String pathFragmentOf(String methodName) {
    Entry e = CATALOG.get(methodName);
    return e == null ? "" : e.pathFragment();
  }
}
