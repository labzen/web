package cn.labzen.web.api.annotation;

import org.springframework.web.bind.annotation.RestController;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标识该 ***接口*** 作为 Labzen Web 的 Controller 使用。
 * <p>
 * 本注解是 {@link RestController} 的组合注解：标注后接口即具备 Spring Controller 语义，
 * 启动期据此发现接口并产出实现物（动态代理或生成子类）。
 * <p>
 * 标注本注解的接口必须继承某个 {@code cn.labzen.web.api.controller.LabzenController} 子接口，
 * 端点集合由该继承链上声明的方法决定，业务服务、资源与主键类型由继承链上的泛型实参决定。
 * <p>
 * 在接口中定义 API 的方式与常规 Controller 类一致，包括路径定义、参数校验、鉴权与文档注解等。
 * 接口方法上的注解在运行时对框架完整可见。
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@RestController
public @interface LabzenRestController {

  /**
   * 业务服务组件的 Bean 名。
   * <p>
   * 仅当同一服务类型在容器中存在多个 Bean 时需要指定；留空时按类型解析。
   */
  String serviceBeanName() default "";
}
