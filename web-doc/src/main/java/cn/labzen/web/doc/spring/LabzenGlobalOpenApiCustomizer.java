package cn.labzen.web.doc.spring;

import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import jakarta.annotation.Nonnull;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 全局 OpenAPI 定制器。
 * <p>
 * 补齐 labzen 标准响应信封相关结构，确保文档完整：把 {@code Response} 信封依赖的 {@code Meta} /
 * {@code Pagination} / {@code Cache} / {@code Security} 作为命名组件登记（即使未被直接引用也能在
 * {@code components.schemas} 中出现），并登记一个描述标准响应信封（{@code code / message / value}，
 * {@code meta} 为可选的附加元信息：分页 / 缓存 / 安全）的全局 200 响应，使未显式声明 200 的接口也有统一口径。
 */
public class LabzenGlobalOpenApiCustomizer implements GlobalOpenApiCustomizer {

  @Override
  public void customise(@Nonnull OpenAPI openApi) {
    Components components = openApi.getComponents();
    if (components == null) {
      components = new Components();
      openApi.setComponents(components);
    }
    components.addSchemas("Meta", metaSchema());
    components.addSchemas("Pagination", paginationSchema());
    components.addSchemas("Cache", cacheSchema());
    components.addSchemas("Security", securitySchema());
    components.addResponses("200",
        new ApiResponse().description("标准响应信封：code / message / value（业务数据）；meta 为可选附加元信息（分页 / 缓存 / 安全）"));
  }

  private static Schema metaSchema() {
    Map<String, Schema> props = new LinkedHashMap<>();
    props.put("requestTime", new Schema().type("string").description("服务器接收到请求的时间"));
    props.put("executionTime", new Schema().type("integer").format("int64")
        .description("服务器处理请求花费的时间（毫秒）"));
    props.put("pagination", new Schema().$ref("#/components/schemas/Pagination").description("分页信息"));
    props.put("cache", new Schema().$ref("#/components/schemas/Cache").description("缓存信息"));
    props.put("security", new Schema().$ref("#/components/schemas/Security").description("安全信息"));
    return new Schema().type("object").description("响应元信息：请求时间、处理时间、分页、缓存、安全")
        .properties(props);
  }

  private static Schema paginationSchema() {
    Map<String, Schema> props = new LinkedHashMap<>();
    props.put("pageable", new Schema().type("boolean").description("是否支持分页"));
    props.put("pageNumber", new Schema().type("integer").format("int32").description("当前页码（从 1 开始）"));
    props.put("pageSize", new Schema().type("integer").format("int32").description("每页数据条数"));
    props.put("totalRecords", new Schema().type("integer").format("int64").description("总记录数"));
    props.put("totalPages", new Schema().type("integer").format("int64").description("总页数"));
    props.put("records", new Schema().type("array").items(new Schema().type("object"))
        .description("当前页的数据记录"));
    return new Schema().type("object").description("分页结果结构").properties(props);
  }

  private static Schema cacheSchema() {
    Map<String, Schema> props = new LinkedHashMap<>();
    props.put("key", new Schema().type("string").description("缓存键，用于区分不同的缓存信息"));
    props.put("expiration", new Schema().type("string").description("缓存过期时间，用于前端判断数据可信周期"));
    return new Schema().type("object").description("缓存信息").properties(props);
  }

  private static Schema securitySchema() {
    Map<String, Schema> props = new LinkedHashMap<>();
    props.put("encryption", new Schema().type("boolean").description("是否对响应数据进行了加密"));
    props.put("checksum", new Schema().type("string").description("返回信息摘要，用于快速校验数据完整性"));
    return new Schema().type("object").description("安全信息").properties(props);
  }
}
