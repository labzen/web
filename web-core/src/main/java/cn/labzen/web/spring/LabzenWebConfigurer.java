package cn.labzen.web.spring;

import cn.labzen.logger.Loggers;
import cn.labzen.logger.kernel.LabzenLogger;
import cn.labzen.logger.kernel.enums.Status;
import cn.labzen.meta.Labzens;
import cn.labzen.web.log.ApiLogInterceptor;
import cn.labzen.web.meta.WebCoreConfiguration;
import cn.labzen.web.spring.runtime.LabzenExceptionCatchingFilter;
import cn.labzen.web.spring.runtime.LabzenHandlerExceptionResolver;
import cn.labzen.web.spring.runtime.LabzenRequestBodyCachingFilter;
import cn.labzen.web.spring.runtime.LabzenRestRequestHandlerInterceptor;
import cn.labzen.web.startup.ControllerMethodResolver;
import cn.labzen.web.util.RequestPaths;
import com.google.common.base.Strings;
import jakarta.annotation.Nonnull;
import org.springframework.beans.BeansException;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.annotation.Bean;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.mvc.support.DefaultHandlerExceptionResolver;
import org.springframework.web.util.UrlPathHelper;

import java.util.List;
import java.util.OptionalInt;
import java.util.stream.IntStream;

import static cn.labzen.web.api.definition.Constants.LOGGER_SCENE_WEB_INIT;

public class LabzenWebConfigurer implements WebMvcConfigurer, ApplicationContextAware {

  private final LabzenLogger logger = Loggers.getLogger(LabzenWebConfigurer.class);

  private ApplicationContext applicationContext;

  @Override
  public void setApplicationContext(@Nonnull ApplicationContext applicationContext) throws BeansException {
    this.applicationContext = applicationContext;
  }

  @Override
  public void addInterceptors(@Nonnull InterceptorRegistry registry) {
    // 注册 API 日志拦截器（在 RestRequestHandlerInterceptor 之前执行）
    ApiLogInterceptor apiLogInterceptor = applicationContext.getBean(ApiLogInterceptor.class);
    registry.addInterceptor(apiLogInterceptor);
    // 版本 Header 强校验与请求计时只作用于 API 路径；文档端点、静态资源等非 API 请求不经过版本协商
    registry.addInterceptor(new LabzenRestRequestHandlerInterceptor())
            .addPathPatterns(RequestPaths.getPrefix() + "/**");
  }

  /**
   * 定义API的前缀等
   */
  @Override
  public void configurePathMatch(@Nonnull PathMatchConfigurer configurer) {
    configurer.setUrlPathHelper(new UrlPathHelper());

    WebCoreConfiguration configuration = Labzens.configurationWith(WebCoreConfiguration.class);

    String apiPathPrefix = configuration.apiPathPrefix();
    if (!Strings.isNullOrEmpty(apiPathPrefix)) {
      logger.atInfo()
            .status(Status.IMPORTANT)
            .scene(LOGGER_SCENE_WEB_INIT)
            .log("系统 API 请求路径统一前缀为：'/" + apiPathPrefix + "'");

      configurer.addPathPrefix(apiPathPrefix, type -> !ControllerMethodResolver.isFrameworkEndpoint(type));
    }
  }

  /**
   * 注册请求体可重复读过滤器（位于异常捕捉过滤器之前，确保下游可多次读取请求体）
   */
  @Bean
  public FilterRegistrationBean<OncePerRequestFilter> requestBodyCachingFilterRegistrationBean() {
    FilterRegistrationBean<OncePerRequestFilter> filterRegistration = new FilterRegistrationBean<>();
    filterRegistration.setFilter(new LabzenRequestBodyCachingFilter());
    filterRegistration.addUrlPatterns("/*");
    filterRegistration.setOrder(Integer.MIN_VALUE);
    return filterRegistration;
  }

  /**
   * 注册异常捕捉过滤器
   */
  @Bean
  public FilterRegistrationBean<OncePerRequestFilter> filterRegistrationBean() {
    LabzenExceptionCatchingFilter labzenExceptionCatchingFilter = applicationContext.getBean(
        LabzenExceptionCatchingFilter.class);
    FilterRegistrationBean<OncePerRequestFilter> filterRegistration = new FilterRegistrationBean<>();
    filterRegistration.setFilter(labzenExceptionCatchingFilter);
    filterRegistration.addUrlPatterns("/*");
    filterRegistration.setOrder(Integer.MIN_VALUE + 1);
    return filterRegistration;
  }

  /**
   * 扩展异常处理解析器
   */
  @Override
  public void extendHandlerExceptionResolvers(@Nonnull List<HandlerExceptionResolver> resolvers) {
    WebCoreConfiguration configuration = Labzens.configurationWith(WebCoreConfiguration.class);
    if (configuration.responseFormattingForcedAll()) {
      OptionalInt found = IntStream.range(0, resolvers.size())
                                   .filter(i -> resolvers.get(i) instanceof DefaultHandlerExceptionResolver)
                                   .findFirst();
      found.ifPresent(i -> {
        LabzenHandlerExceptionResolver labzenHandlerExceptionResolver = applicationContext.getBean(
            LabzenHandlerExceptionResolver.class);
        resolvers.add(i, labzenHandlerExceptionResolver);
      });
    }
  }
}
