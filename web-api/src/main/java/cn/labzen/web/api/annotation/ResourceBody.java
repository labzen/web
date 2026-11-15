package cn.labzen.web.api.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标准资源入参标注注解。
 * <p>
 * 标注在 Controller 接口方法的资源参数上，表示该参数的绑定结构由框架统一决定：
 * 由 {@code web.core.controller.resource-binding} 配置（可选值 {@code FORM}、{@code JSON}，
 * 默认 {@code FORM}）决定落为表单绑定还是请求体绑定。
 * <p>
 * 因此，同一个 Controller 接口可以在不改动任何代码的前提下，通过配置切换资源入参的传递方式
 * （{@code application/x-www-form-urlencoded} 或 {@code application/json}）。
 * <p>
 * 若参数上同时显式声明了 Spring 的绑定注解（如 {@code @RequestBody}、{@code @ModelAttribute}、
 * {@code @RequestParam}、{@code @PathVariable} 等），则以显式声明为准，本注解不生效。
 * <p>
 * GET 请求入口不存在请求体，其参数不应使用本注解；若使用，启动期会给出告警。
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.PARAMETER)
public @interface ResourceBody {

}
