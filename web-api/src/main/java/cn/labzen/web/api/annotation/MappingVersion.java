package cn.labzen.web.api.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * API 版本映射注解。
 * <p>
 * 注解在 Controller 接口或方法上，指定 API 的版本号。版本在请求中的落型由
 * {@code web.core.api-version.carrier} 配置决定：
 * <p>
 * <b>URI</b>：请求路径前置版本标识，例如 {@code DELETE /v8/resource/{id}}，
 * 前缀文本由 {@code web.core.api-version.prefix} 配置
 * <p>
 * <b>HEADER</b>：请求头携带版本，例如 {@code Accept: application/vnd.app.v8+json}，
 * vnd 名称由 {@code web.core.controller.version.header-vnd} 配置
 * <p>
 * <b>PARAMETER</b>：请求参数携带版本，例如 {@code ?version=v8}，
 * 参数名由 {@code web.core.controller.version.param} 配置
 * <p>
 * 未标注本注解的端点使用 {@code web.core.controller.version.base} 作为版本号；
 * 方法级声明优先于类级声明。
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.TYPE, ElementType.METHOD})
public @interface MappingVersion {

  /**
   * 版本号
   */
  int value();
}
