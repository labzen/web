package cn.labzen.web.doc.spring;

import cn.labzen.web.api.annotation.StandardEndpoint;
import cn.labzen.web.doc.StandardEndpointDocTemplates;
import io.swagger.v3.oas.models.Operation;
import jakarta.annotation.Nonnull;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;

/**
 * 标准端点文档定制器。
 * <p>
 * 读取接口方法上的 {@link StandardEndpoint}，按端点类型展开默认摘要、说明、成功响应说明与参数说明；
 * 业务方已显式声明的部分不覆盖。
 * <p>
 * {@code Ordered} 取最低优先级，在补齐元数据与响应信封的定制器之后执行，只填仍为空的描述字段。
 */
public class StandardEndpointOperationCustomizer implements OperationCustomizer, Ordered {

  @Override
  public Operation customize(@Nonnull Operation operation, @Nonnull HandlerMethod handlerMethod) {
    Method method = handlerMethod.getMethod();
    if (method == null) {
      return operation;
    }
    StandardEndpoint marker = AnnotatedElementUtils.findMergedAnnotation(method, StandardEndpoint.class);
    if (marker == null) {
      return operation;
    }
    return StandardEndpointDocTemplates.merge(marker.value(), operation);
  }

  @Override
  public int getOrder() {
    return Ordered.LOWEST_PRECEDENCE;
  }
}
