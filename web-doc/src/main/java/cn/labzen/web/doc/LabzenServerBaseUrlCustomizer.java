package cn.labzen.web.doc;

import org.springdoc.core.customizers.ServerBaseUrlCustomizer;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpRequest;
import org.springframework.web.util.UriComponentsBuilder;

/**
 * OpenAPI 服务基址定制器（T3.7）。
 * <p>
 * 把 {@code servers[].url} 修正为「servlet context-path + API 前缀」的实际基址，使文档中的 Server 与运行时一致
 * （含反向代理、{@code /api} 前缀、context-path 场景）。API 前缀默认 {@code /api}，可由
 * {@code web.doc.server.api-prefix} 覆盖（反向代理已带前缀时设为空）。
 * <p>
 * SpringDoc 2.6.0 的 {@link ServerBaseUrlCustomizer#customize(String, HttpRequest)} 返回改造后的基址字符串，
 * 故此处在传入基址的路径段上追加 API 前缀后返回。
 */
public class LabzenServerBaseUrlCustomizer implements ServerBaseUrlCustomizer, Ordered {

  private final Environment environment;

  public LabzenServerBaseUrlCustomizer(Environment environment) {
    this.environment = environment;
  }

  @Override
  public String customize(String serverBaseUrl, HttpRequest request) {
    String apiPrefix = environment.getProperty("web.doc.server.api-prefix", "/api");
    if (apiPrefix.isBlank() || serverBaseUrl == null) {
      return serverBaseUrl;
    }
    try {
      UriComponentsBuilder builder = UriComponentsBuilder.fromUriString(serverBaseUrl);
      String existing = builder.build().getPath();
      String newPath = (existing == null ? "" : existing).replaceAll("/+$", "") + apiPrefix;
      return builder.replacePath(newPath).build().toUriString();
    } catch (Exception e) {
      return serverBaseUrl;
    }
  }

  @Override
  public int getOrder() {
    return Ordered.HIGHEST_PRECEDENCE;
  }
}
