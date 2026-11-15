package cn.labzen.web.api.annotation;

import cn.labzen.web.api.definition.StandardEndpointKind;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标识接口方法属于标准端点。
 * <p>
 * 标注在标准 Controller 接口族的方法上，供 API 文档框架按 {@link StandardEndpointKind}
 * 展开该端点的默认描述（摘要、说明、响应结构、参数说明）。
 * <p>
 * 业务方在继承的标准方法上显式声明的文档注解优先于默认描述；默认描述只填充未被显式声明的部分。
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface StandardEndpoint {

  /**
   * 标准端点类型
   */
  StandardEndpointKind value();
}
