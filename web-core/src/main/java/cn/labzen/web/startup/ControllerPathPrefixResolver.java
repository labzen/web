package cn.labzen.web.startup;

import org.springframework.util.StringValueResolver;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;

import java.util.Map;
import java.util.function.Predicate;

/**
 * API 路径前缀解析器。
 * <p>
 * 把统一前缀（如 {@code /api}）前置到请求映射路径上，前缀来源为 Web MVC 的路径前缀配置。
 */
public final class ControllerPathPrefixResolver {

  private ControllerPathPrefixResolver() {
  }

  /**
   * 解析适用于指定 Controller 的路径前缀
   *
   * @param controllerType Controller 接口
   * @param pathPrefixes   已配置的路径前缀
   * @param valueResolver  占位符解析器，可为 {@code null}
   * @return 前缀文本；无匹配前缀时返回 {@code null}
   */
  public static String resolve(Class<?> controllerType,
                               Map<String, Predicate<Class<?>>> pathPrefixes,
                               StringValueResolver valueResolver) {
    if (controllerType == null || pathPrefixes == null || pathPrefixes.isEmpty()) {
      return null;
    }
    for (Map.Entry<String, Predicate<Class<?>>> entry : pathPrefixes.entrySet()) {
      Predicate<Class<?>> predicate = entry.getValue();
      if (predicate != null && predicate.test(controllerType)) {
        String prefix = entry.getKey();
        if (valueResolver != null && prefix != null) {
          prefix = valueResolver.resolveStringValue(prefix);
        }
        return prefix;
      }
    }
    return null;
  }

  /**
   * 把路径前缀应用到请求映射上
   *
   * @param info          请求映射信息
   * @param controllerType Controller 接口
   * @param pathPrefixes   已配置的路径前缀
   * @param valueResolver  占位符解析器，可为 {@code null}
   * @param configuration  映射构建配置，可为 {@code null}
   * @return 应用前缀后的映射信息
   */
  public static RequestMappingInfo apply(RequestMappingInfo info,
                                         Class<?> controllerType,
                                         Map<String, Predicate<Class<?>>> pathPrefixes,
                                         StringValueResolver valueResolver,
                                         RequestMappingInfo.BuilderConfiguration configuration) {
    if (info == null) {
      return null;
    }
    String prefix = resolve(controllerType, pathPrefixes, valueResolver);
    if (prefix == null || prefix.isBlank()) {
      return info;
    }

    RequestMappingInfo.BuilderConfiguration config = (configuration != null)
        ? configuration
        : new RequestMappingInfo.BuilderConfiguration();
    return RequestMappingInfo.paths(prefix).options(config).build().combine(info);
  }
}
