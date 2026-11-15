package cn.labzen.web.spring.runtime;

import cn.labzen.logger.Loggers;
import cn.labzen.logger.kernel.LabzenLogger;
import cn.labzen.logger.kernel.enums.Status;
import cn.labzen.web.api.annotation.Abandoned;
import cn.labzen.web.api.annotation.ResourceBody;
import cn.labzen.web.startup.ControllerMethodResolver;
import cn.labzen.web.startup.ControllerPathPrefixResolver;
import cn.labzen.web.startup.ControllerVersionOptions;
import cn.labzen.web.startup.ControllerVersionResolver;
import jakarta.annotation.Nonnull;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.context.EmbeddedValueResolverAware;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.lang.Nullable;
import org.springframework.util.StringValueResolver;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.condition.RequestCondition;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.lang.annotation.Annotation;
import java.lang.reflect.AnnotatedElement;
import java.lang.reflect.Method;
import java.util.Set;

import static cn.labzen.web.api.definition.Constants.LOGGER_SCENE_WEB_INIT;

/**
 * Labzen Controller 请求映射。
 * <p>
 * 映射语义以 Controller 接口方法为唯一来源：
 * <ul>
 *   <li>映射解析把实现物上的方法还原为接口方法，注解与泛型签名均从接口方法读取；</li>
 *   <li>标注 {@link Abandoned} 的端点不注册映射，请求以 404 结束；</li>
 *   <li>版本号按 {@code api-version.carrier} 落为路径前缀、produces 或查询参数；</li>
 *   <li>统一 API 路径前缀（如 {@code /api}）前置在版本路径之前。</li>
 * </ul>
 */
public class LabzenControllerHandlerMapping extends RequestMappingHandlerMapping implements
                                                                              EmbeddedValueResolverAware {

  private final LabzenLogger logger = Loggers.getLogger(LabzenControllerHandlerMapping.class);

  private final ControllerVersionOptions versionOptions;

  private StringValueResolver valueResolver;

  public LabzenControllerHandlerMapping(ControllerVersionOptions versionOptions) {
    this.versionOptions = versionOptions;
  }

  @Override
  public void setEmbeddedValueResolver(@Nonnull StringValueResolver resolver) {
    this.valueResolver = resolver;
    super.setEmbeddedValueResolver(resolver);
  }

  /**
   * Controller 实现物的判定
   * <p>
   * 生成的实现类不复制注解，需沿其实现的接口命中 Controller 语义。
   */
  @Override
  protected boolean isHandler(@Nonnull Class<?> beanType) {
    return super.isHandler(beanType)
        || ControllerMethodResolver.isLabzenController(beanType)
        || ControllerMethodResolver.isLabzenController(ControllerMethodResolver.resolveControllerType(beanType));
  }

  @Override
  protected RequestMappingInfo getMappingForMethod(@Nonnull Method method, @Nonnull Class<?> handlerType) {
    Class<?> controllerType = ControllerMethodResolver.resolveControllerType(handlerType);
    Method endpoint = ControllerMethodResolver.isLabzenController(controllerType)
        ? ControllerMethodResolver.resolve(handlerType, method)
        : null;

    if (endpoint != null && AnnotatedElementUtils.hasAnnotation(endpoint, Abandoned.class)) {
      return null;
    }

    Method mappingMethod = (endpoint != null && AnnotatedElementUtils.hasAnnotation(endpoint, RequestMapping.class))
        ? endpoint
        : method;

    RequestMappingInfo info = createRequestMappingInfo(mappingMethod);
    if (info == null) {
      return null;
    }

    Class<?> mappingType = (controllerType != null) ? controllerType : handlerType;
    RequestMappingInfo typeInfo = createRequestMappingInfo(mappingType);
    if (typeInfo != null) {
      info = typeInfo.combine(info);
    }

    RequestMappingInfo.BuilderConfiguration configuration = getBuilderConfiguration();
    if (info.isEmptyMapping()) {
      info = info.mutate().paths("", "/").options(configuration).build();
    }

    if (!ControllerMethodResolver.isFrameworkEndpoint(mappingType)) {
      info = ControllerVersionResolver.apply(info, mappingMethod, mappingType, versionOptions, configuration);
      info = ControllerPathPrefixResolver.apply(info, mappingType, getPathPrefixes(), valueResolver, configuration);
    }

    warnOnResourceBodyWithoutBody(info, mappingMethod);
    return info;
  }

  /**
   * GET 端点不存在请求体，其 {@code @ResourceBody} 参数按表单绑定处理
   */
  private void warnOnResourceBodyWithoutBody(RequestMappingInfo info, Method method) {
    Set<RequestMethod> methods = info.getMethodsCondition().getMethods();
    if (methods.size() != 1 || !methods.contains(RequestMethod.GET)) {
      return;
    }
    for (Annotation[] annotations : method.getParameterAnnotations()) {
      for (Annotation annotation : annotations) {
        if (annotation instanceof ResourceBody) {
          logger.atWarn()
                .scene(LOGGER_SCENE_WEB_INIT)
                .status(Status.FIXME)
                .log("GET 端点不存在请求体，@ResourceBody 参数按表单绑定处理：{}#{}",
                     method.getDeclaringClass().getName(),
                     method.getName());
          return;
        }
      }
    }
  }

  @Override
  protected HandlerMethod createHandlerMethod(@Nonnull Object handler, @Nonnull Method method) {
    Class<?> handlerType = handlerType(handler);
    Class<?> controllerType = ControllerMethodResolver.resolveControllerType(handlerType);
    if (!ControllerMethodResolver.isLabzenController(controllerType)) {
      return super.createHandlerMethod(handler, method);
    }

    Method endpoint = ControllerMethodResolver.resolve(handlerType, method);
    if (endpoint == null) {
      return super.createHandlerMethod(handler, method);
    }

    if (handler instanceof String beanName) {
      return new ControllerHandlerMethod(beanName,
                                         obtainApplicationContext().getAutowireCapableBeanFactory(),
                                         endpoint,
                                         controllerType);
    }
    return new ControllerHandlerMethod(handler, endpoint, controllerType);
  }

  private Class<?> handlerType(Object handler) {
    if (handler instanceof String beanName) {
      return obtainApplicationContext().getType(beanName);
    }
    return handler.getClass();
  }

  @Nullable
  private RequestMappingInfo createRequestMappingInfo(AnnotatedElement element) {
    RequestMapping requestMapping = AnnotatedElementUtils.findMergedAnnotation(element, RequestMapping.class);
    if (requestMapping == null) {
      return null;
    }
    RequestCondition<?> condition = (element instanceof Class<?> type)
        ? getCustomTypeCondition(type)
        : getCustomMethodCondition((Method) element);
    return super.createRequestMappingInfo(requestMapping, condition);
  }

  /**
   * 以 Controller 接口为参数解析上下文的处理方法。
   * <p>
   * 实现物不是 Controller 接口本身时，泛型实参只能从接口上解析，因此把接口作为参数所属类型。
   */
  static final class ControllerHandlerMethod extends HandlerMethod {

    private final Class<?> controllerType;

    ControllerHandlerMethod(Object bean, Method method, Class<?> controllerType) {
      super(bean, method);
      this.controllerType = controllerType;
    }

    ControllerHandlerMethod(String beanName, BeanFactory beanFactory, Method method, Class<?> controllerType) {
      super(beanName, beanFactory, method);
      this.controllerType = controllerType;
    }

    /**
     * 解析实际 Bean 实例后保持接口为参数解析上下文
     */
    @Override
    public HandlerMethod createWithResolvedBean() {
      HandlerMethod resolved = super.createWithResolvedBean();
      if (resolved instanceof ControllerHandlerMethod || resolved.getBean() instanceof String) {
        return resolved;
      }
      return new ControllerHandlerMethod(resolved.getBean(), resolved.getMethod(), controllerType);
    }

    @Override
    public Class<?> getBeanType() {
      return (controllerType != null) ? controllerType : super.getBeanType();
    }

    @Override
    protected Class<?> getContainingClass() {
      return (controllerType != null) ? controllerType : super.getContainingClass();
    }
  }
}
