package cn.labzen.web.spring.runtime;

import cn.labzen.web.api.annotation.ResourceBody;
import jakarta.annotation.Nonnull;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.mvc.method.annotation.RequestResponseBodyMethodProcessor;
import org.springframework.web.servlet.mvc.method.annotation.ServletModelAttributeMethodProcessor;

import java.lang.annotation.Annotation;
import java.util.List;
import java.util.Objects;

/**
 * 标准资源入参解析器。
 * <p>
 * 处理标注 {@link ResourceBody} 的资源参数，绑定方式由 {@code core.controller.resource-binding} 决定：
 * {@code JSON} 时按请求体反序列化，{@code FORM}（默认）时按表单/查询参数绑定。
 * 绑定、校验与 {@code BindingResult} 语义全部委托 Spring 原生处理器完成。
 * <p>
 * 参数上若已显式声明 Spring 绑定注解（如 {@code @RequestBody}、{@code @ModelAttribute}、
 * {@code @RequestParam}、{@code @PathVariable}），以显式声明为准，本解析器不接管。
 * <p>
 * 无请求体的 HTTP 方法（GET、HEAD、OPTIONS、DELETE）即使配置为 {@code JSON} 也按表单绑定处理。
 */
public class ResourceBodyArgumentResolver implements HandlerMethodArgumentResolver {

  /**
   * Spring MVC 参数绑定注解所在包，用于判定参数是否已显式声明绑定方式
   */
  private static final String SPRING_BIND_ANNOTATION_PACKAGE = "org.springframework.web.bind.annotation.";

  /**
   * 表单绑定处理器，绑定、校验与 BindingResult 语义均使用 Spring 原生实现
   */
  private final ServletModelAttributeMethodProcessor formBinding = new ServletModelAttributeMethodProcessor(true);

  private final RequestResponseBodyMethodProcessor jsonBinding;

  private final boolean jsonPreferred;

  /**
   * @param resourceBinding {@code FORM} 或 {@code JSON}
   * @param resolvers       当前参数解析器链，用于复用已有的请求体处理器
   * @param converters      HTTP 消息转换器，仅在链中缺少请求体处理器时用于兜底
   */
  public ResourceBodyArgumentResolver(String resourceBinding,
                                      List<HandlerMethodArgumentResolver> resolvers,
                                      List<HttpMessageConverter<?>> converters) {
    this.jsonPreferred = "JSON".equalsIgnoreCase((resourceBinding == null) ? "" : resourceBinding.trim());
    this.jsonBinding = findJsonProcessor(resolvers, converters);
  }

  @Override
  public boolean supportsParameter(MethodParameter parameter) {
    return parameter.hasParameterAnnotation(ResourceBody.class) && !hasExplicitBinding(parameter);
  }

  @Override
  public Object resolveArgument(@Nonnull MethodParameter parameter,
                                ModelAndViewContainer mavContainer,
                                @Nonnull NativeWebRequest webRequest,
                                WebDataBinderFactory binderFactory) throws Exception {
    Objects.requireNonNull(mavContainer, "ResourceBodyArgumentResolver requires ModelAndViewContainer");
    Objects.requireNonNull(binderFactory, "ResourceBodyArgumentResolver requires WebDataBinderFactory");

    HandlerMethodArgumentResolver delegate = useJsonBinding(webRequest) ? jsonBinding : formBinding;
    return delegate.resolveArgument(parameter, mavContainer, webRequest, binderFactory);
  }

  /**
   * 是否按请求体绑定：配置为 JSON 且当前请求方法允许携带请求体
   */
  private boolean useJsonBinding(NativeWebRequest webRequest) {
    if (!jsonPreferred) {
      return false;
    }
    HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
    if (request == null) {
      return true;
    }
    String method = request.getMethod();
    return "POST".equalsIgnoreCase(method)
        || "PUT".equalsIgnoreCase(method)
        || "PATCH".equalsIgnoreCase(method);
  }

  /**
   * 判断参数是否已显式声明 Spring 绑定方式
   */
  private boolean hasExplicitBinding(MethodParameter parameter) {
    for (Annotation annotation : parameter.getParameterAnnotations()) {
      if (annotation.annotationType().getName().startsWith(SPRING_BIND_ANNOTATION_PACKAGE)) {
        return true;
      }
    }
    return false;
  }

  private RequestResponseBodyMethodProcessor findJsonProcessor(List<HandlerMethodArgumentResolver> resolvers,
                                                               List<HttpMessageConverter<?>> converters) {
    if (resolvers != null) {
      for (HandlerMethodArgumentResolver resolver : resolvers) {
        if (resolver instanceof RequestResponseBodyMethodProcessor processor) {
          return processor;
        }
      }
    }
    return new RequestResponseBodyMethodProcessor((converters == null) ? List.of() : converters);
  }
}
