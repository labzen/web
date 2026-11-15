package cn.labzen.web.startup;

import cn.labzen.web.api.annotation.MappingVersion;
import cn.labzen.web.api.annotation.runtime.APIVersion;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

import java.lang.reflect.Method;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * API 版本落型解析器。
 * <p>
 * 在映射解析阶段把版本号按配置的 carrier 落到 {@link RequestMappingInfo} 上：
 * URI 落为路径前缀，HEADER 落为 produces，PARAMETER 落为查询参数。
 */
public final class ControllerVersionResolver {

  private static final String DEFAULT_HEADER_VND = "app";

  private ControllerVersionResolver() {
  }

  /**
   * 把版本信息应用到请求映射上
   *
   * @param info          由接口方法构建的映射信息
   * @param endpoint      接口方法
   * @param controllerType Controller 接口，用于读取类级版本声明
   * @param options       版本映射选项
   * @param configuration 映射构建配置，可为 {@code null}
   * @return 应用版本后的映射信息
   */
  public static RequestMappingInfo apply(RequestMappingInfo info,
                                         Method endpoint,
                                         Class<?> controllerType,
                                         ControllerVersionOptions options,
                                         RequestMappingInfo.BuilderConfiguration configuration) {
    if (info == null || endpoint == null || options == null || !options.active()) {
      return info;
    }

    int version = resolveVersion(endpoint, controllerType, options);
    return switch (options.carrier()) {
      case URI -> applyPath(info, uriSegment(endpoint, options, version), configuration);
      case HEADER -> applyProduces(info, headerMediaType(options, version));
      case PARAMETER -> applyParam(info, paramExpression(options, version));
      case DISABLE -> info;
    };
  }

  private static RequestMappingInfo applyPath(RequestMappingInfo info,
                                              String segment,
                                              RequestMappingInfo.BuilderConfiguration configuration) {
    RequestMappingInfo.BuilderConfiguration config = (configuration != null)
        ? configuration
        : new RequestMappingInfo.BuilderConfiguration();
    return RequestMappingInfo.paths(segment).options(config).build().combine(info);
  }

  private static RequestMappingInfo applyProduces(RequestMappingInfo info, String mediaType) {
    Set<String> expressions = new LinkedHashSet<>();
    info.getProducesCondition().getExpressions().forEach(expression -> expressions.add(expression.toString()));
    expressions.add(mediaType);
    return info.mutate().produces(expressions.toArray(new String[0])).build();
  }

  private static RequestMappingInfo applyParam(RequestMappingInfo info, String expression) {
    Set<String> expressions = new LinkedHashSet<>();
    info.getParamsCondition().getExpressions().forEach(item -> expressions.add(item.toString()));
    expressions.add(expression);
    return info.mutate().params(expressions.toArray(new String[0])).build();
  }

  /**
   * 解析端点版本号：方法级声明优先于类级声明，均未声明时使用配置的基准版本
   */
  private static int resolveVersion(Method endpoint, Class<?> controllerType, ControllerVersionOptions options) {
    MappingVersion methodVersion = AnnotatedElementUtils.findMergedAnnotation(endpoint, MappingVersion.class);
    if (methodVersion != null) {
      return methodVersion.value();
    }
    if (controllerType != null) {
      MappingVersion typeVersion = AnnotatedElementUtils.findMergedAnnotation(controllerType, MappingVersion.class);
      if (typeVersion != null) {
        return typeVersion.value();
      }
    }
    return options.baseVersion();
  }

  private static String uriSegment(Method endpoint, ControllerVersionOptions options, int version) {
    APIVersion declared = AnnotatedElementUtils.findMergedAnnotation(endpoint, APIVersion.class);
    if (declared != null && declared.value() != null && !declared.value().isBlank()) {
      return declared.value().trim();
    }
    String prefix = (options.prefix() == null) ? "" : options.prefix().trim();
    return prefix + version;
  }

  private static String headerMediaType(ControllerVersionOptions options, int version) {
    String vnd = (options.headerVnd() == null || options.headerVnd().isBlank())
        ? DEFAULT_HEADER_VND
        : options.headerVnd().trim();
    return "application/vnd." + vnd + ".v" + version + "+json";
  }

  private static String paramExpression(ControllerVersionOptions options, int version) {
    String paramName = (options.paramName() == null || options.paramName().isBlank())
        ? "version"
        : options.paramName().trim();
    return paramName + "=v" + version;
  }
}
