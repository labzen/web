package cn.labzen.web.doc;

import cn.labzen.web.api.definition.StandardEndpointKind;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.parameters.Parameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;

import java.util.List;
import java.util.Map;

/**
 * 标准端点文档模板。
 * <p>
 * 按 {@link StandardEndpointKind} 给出摘要、说明、成功响应说明与参数说明的默认文本，
 * 只填充业务方未显式声明的字段：已声明的内容保持原值，声明优先级为 业务注解 &gt; 模板 &gt; 空。
 */
public final class StandardEndpointDocTemplates {

  private static final String SUCCESS_RESPONSE = "200";

  private static final Map<StandardEndpointKind, Template> TEMPLATES = Map.ofEntries(
      Map.entry(StandardEndpointKind.CREATE,
                new Template("创建资源",
                             "创建一条资源记录，资源数据由请求体或表单提交，响应为标准响应信封。",
                             "创建成功",
                             Map.of("resource", "待创建的资源数据"))),
      Map.entry(StandardEndpointKind.EDIT,
                new Template("修改资源",
                             "按主键修改资源，未提交的字段保持原值。",
                             "修改成功",
                             Map.of("id", "资源主键", "resource", "待修改的资源数据"))),
      Map.entry(StandardEndpointKind.REMOVE,
                new Template("删除资源",
                             "按主键删除单个资源。",
                             "删除成功",
                             Map.of("id", "资源主键"))),
      Map.entry(StandardEndpointKind.REMOVES,
                new Template("批量删除资源",
                             "按主键集合批量删除资源。",
                             "删除成功",
                             Map.of("ids", "待删除的资源主键集合"))),
      Map.entry(StandardEndpointKind.INFO,
                new Template("查询资源详情",
                             "按主键查询单个资源的详情。",
                             "查询成功",
                             Map.of("id", "资源主键"))),
      Map.entry(StandardEndpointKind.FIND,
                new Template("查询资源列表",
                             "按条件分页查询资源列表。",
                             "查询成功",
                             Map.of("resource", "查询条件（可附带分页参数）"))),
      Map.entry(StandardEndpointKind.FILE_EXPORT,
                new Template("导出资源",
                             "按条件导出资源文件。",
                             "导出成功，响应为文件流",
                             Map.of("format", "导出文件格式", "resource", "导出条件"))),
      Map.entry(StandardEndpointKind.FILE_IMPORT,
                new Template("导入资源",
                             "上传文件导入资源数据。",
                             "导入成功",
                             Map.of("multipartFile", "待导入的文件"))),
      Map.entry(StandardEndpointKind.FILE_IMPORT_TEMPLATE,
                new Template("下载导入模板",
                             "下载资源导入模板文件。",
                             "下载成功，响应为文件流",
                             Map.of())));

  private StandardEndpointDocTemplates() {
  }

  /**
   * 把标准端点的默认文档合并进接口描述
   *
   * @param kind      标准端点类型
   * @param operation 已由 SpringDoc 反射出的接口描述
   * @return 合并后的接口描述
   */
  public static Operation merge(StandardEndpointKind kind, Operation operation) {
    if (kind == null || operation == null) {
      return operation;
    }
    Template template = TEMPLATES.get(kind);
    if (template == null) {
      return operation;
    }

    if (isBlank(operation.getSummary())) {
      operation.setSummary(template.summary());
    }
    if (isBlank(operation.getDescription())) {
      operation.setDescription(template.description());
    }
    mergeSuccessResponse(operation, template);
    mergeParameters(operation, template);
    return operation;
  }

  private static void mergeSuccessResponse(Operation operation, Template template) {
    ApiResponses responses = operation.getResponses();
    if (responses == null) {
      responses = new ApiResponses();
      operation.setResponses(responses);
    }
    ApiResponse success = responses.get(SUCCESS_RESPONSE);
    if (success == null) {
      success = new ApiResponse();
      responses.putIfAbsent(SUCCESS_RESPONSE, success);
    }
    if (isBlank(success.getDescription())) {
      success.setDescription(template.successDescription());
    }
  }

  private static void mergeParameters(Operation operation, Template template) {
    List<Parameter> parameters = operation.getParameters();
    if (parameters == null || parameters.isEmpty() || template.parameterDescriptions().isEmpty()) {
      return;
    }
    for (Parameter parameter : parameters) {
      String description = template.parameterDescriptions().get(parameter.getName());
      if (description != null && isBlank(parameter.getDescription())) {
        parameter.setDescription(description);
      }
    }
  }

  private static boolean isBlank(String text) {
    return text == null || text.isBlank();
  }

  /**
   * 单个标准端点的默认文档
   *
   * @param summary               摘要
   * @param description           说明
   * @param successDescription    成功响应说明
   * @param parameterDescriptions 参数名与参数说明
   */
  private record Template(String summary,
                          String description,
                          String successDescription,
                          Map<String, String> parameterDescriptions) {
  }
}
