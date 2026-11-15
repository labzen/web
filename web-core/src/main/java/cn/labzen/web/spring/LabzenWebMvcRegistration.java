package cn.labzen.web.spring;

import cn.labzen.meta.Labzens;
import cn.labzen.web.meta.WebCoreConfiguration;
import cn.labzen.web.spring.runtime.LabzenControllerHandlerMapping;
import cn.labzen.web.spring.runtime.PageableCompatibleArgumentResolver;
import cn.labzen.web.spring.runtime.ResourceBodyArgumentResolver;
import cn.labzen.web.startup.ControllerVersionOptions;
import com.google.common.collect.Lists;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.web.servlet.WebMvcRegistrations;
import org.springframework.context.annotation.Bean;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.List;

public class LabzenWebMvcRegistration implements WebMvcRegistrations {

  @Bean
  public InitializingBean initPageableArgumentResolver(RequestMappingHandlerAdapter adapter) {
    return () -> {
      List<HandlerMethodArgumentResolver> argumentResolvers = adapter.getArgumentResolvers();
      if (argumentResolvers == null) {
        argumentResolvers = new ArrayList<>();
      }

      String resourceBinding = Labzens.configurationWith(WebCoreConfiguration.class).controllerResourceBinding();
      List<HandlerMethodArgumentResolver> newResolversCollection = Lists.newArrayList(
          new ResourceBodyArgumentResolver(resourceBinding, argumentResolvers, adapter.getMessageConverters()));
      newResolversCollection.add(new PageableCompatibleArgumentResolver());
      newResolversCollection.addAll(argumentResolvers);
      adapter.setArgumentResolvers(newResolversCollection);
    };
  }

  /**
   * 注册 {@link LabzenControllerHandlerMapping}，统一承担映射解析与 API 版本落型
   */
  @Override
  public RequestMappingHandlerMapping getRequestMappingHandlerMapping() {
    WebCoreConfiguration configuration = Labzens.configurationWith(WebCoreConfiguration.class);
    return new LabzenControllerHandlerMapping(ControllerVersionOptions.from(configuration));
  }
}
