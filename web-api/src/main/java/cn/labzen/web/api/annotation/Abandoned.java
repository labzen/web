package cn.labzen.web.api.annotation;

import java.lang.annotation.*;

/**
 * 标识 Controller 接口方法已弃用的注解。
 * <p>
 * 使用此注解标记的接口方法将不再作为增删改查的 Restful API 入口。
 * 启动期不为该方法注册请求映射，请求以 404 结束。
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Abandoned {

}
