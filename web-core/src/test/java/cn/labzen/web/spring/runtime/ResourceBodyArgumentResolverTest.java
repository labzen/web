package cn.labzen.web.spring.runtime;

import cn.labzen.web.api.annotation.ResourceBody;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.json.MappingJackson2HttpMessageConverter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.mvc.method.annotation.RequestResponseBodyMethodProcessor;
import org.springframework.web.servlet.mvc.method.annotation.ServletRequestDataBinderFactory;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code @ResourceBody} 参数解析器测试。
 * <p>
 * 覆盖接管判据（显式绑定注解优先）与 FORM / JSON 两种绑定形态。
 */
class ResourceBodyArgumentResolverTest {

  @Test
  void supportsResourceBodyParameterOnly() throws Exception {
    ResourceBodyArgumentResolver resolver = formResolver();

    Assertions.assertTrue(resolver.supportsParameter(parameterOf("resourceOnly", Resource.class)));
    Assertions.assertFalse(resolver.supportsParameter(parameterOf("explicitBody", Resource.class)),
                           "显式 @RequestBody 优先，不由本解析器接管");
    Assertions.assertFalse(resolver.supportsParameter(parameterOf("explicitModel", Resource.class)),
                           "显式 @ModelAttribute 优先，不由本解析器接管");
    Assertions.assertFalse(resolver.supportsParameter(parameterOf("explicitParam", Resource.class)));
    Assertions.assertFalse(resolver.supportsParameter(parameterOf("plain", Resource.class)));
  }

  @Test
  void bindsFormParametersByDefault() throws Exception {
    ResourceBodyArgumentResolver resolver = formResolver();
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/demo");
    request.addParameter("name", "表单值");

    Object resolved = resolver.resolveArgument(parameterOf("resourceOnly", Resource.class),
                                               new ModelAndViewContainer(),
                                               new ServletWebRequest(request),
                                               new ServletRequestDataBinderFactory(new ArrayList<>(), null));

    Assertions.assertInstanceOf(Resource.class, resolved);
    Assertions.assertEquals("表单值", ((Resource) resolved).getName());
  }

  @Test
  void bindsRequestBodyWhenConfiguredAsJson() throws Exception {
    ResourceBodyArgumentResolver resolver = jsonResolver();
    MockHttpServletRequest request = new MockHttpServletRequest("POST", "/demo");
    request.setContentType("application/json");
    request.setContent("{\"name\":\"请求体值\"}".getBytes(StandardCharsets.UTF_8));

    Object resolved = resolver.resolveArgument(parameterOf("resourceOnly", Resource.class),
                                               new ModelAndViewContainer(),
                                               new ServletWebRequest(request),
                                               new ServletRequestDataBinderFactory(new ArrayList<>(), null));

    Assertions.assertInstanceOf(Resource.class, resolved);
    Assertions.assertEquals("请求体值", ((Resource) resolved).getName());
  }

  @Test
  void fallsBackToFormBindingOnRequestWithoutBody() throws Exception {
    ResourceBodyArgumentResolver resolver = jsonResolver();
    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/demo");
    request.addParameter("name", "查询值");

    Object resolved = resolver.resolveArgument(parameterOf("resourceOnly", Resource.class),
                                               new ModelAndViewContainer(),
                                               new ServletWebRequest(request),
                                               new ServletRequestDataBinderFactory(new ArrayList<>(), null));

    Assertions.assertEquals("查询值", ((Resource) resolved).getName());
  }

  private ResourceBodyArgumentResolver formResolver() {
    return new ResourceBodyArgumentResolver("FORM", List.of(), converters());
  }

  private ResourceBodyArgumentResolver jsonResolver() {
    List<HandlerMethodArgumentResolver> chain = List.of(
        new RequestResponseBodyMethodProcessor(converters()));
    return new ResourceBodyArgumentResolver("JSON", chain, converters());
  }

  private List<HttpMessageConverter<?>> converters() {
    return List.of(new MappingJackson2HttpMessageConverter());
  }

  private MethodParameter parameterOf(String methodName, Class<?> parameterType) throws Exception {
    return new MethodParameter(SampleController.class.getDeclaredMethod(methodName, parameterType), 0);
  }

  @SuppressWarnings("unused")
  private static class SampleController {

    void resourceOnly(@ResourceBody Resource resource) {
    }

    void explicitBody(@ResourceBody @RequestBody Resource resource) {
    }

    void explicitModel(@ResourceBody @ModelAttribute Resource resource) {
    }

    void explicitParam(@ResourceBody @RequestParam("resource") Resource resource) {
    }

    void plain(Resource resource) {
    }
  }

  public static class Resource {

    private String name;

    public String getName() {
      return name;
    }

    public void setName(String name) {
      this.name = name;
    }
  }
}
