package cn.labzen.web.api.doc;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标注在 APT 生成的 Controller 实现类上，指向其对应的文档元数据类。
 * <p>
 * APT 在生成 Controller 实现类时，会一并写入本注解（value 为对应的 {@link ApiDocMetadata} 实现类）。
 * web-doc 运行时从 {@code HandlerMethod.getBeanType()} 读取本注解（RUNTIME 保留 + 标准 Spring 语义），
 * 据此定位元数据类并合并进 OpenAPI。
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
public @interface LabzenApiDoc {

  /**
   * 该 Controller 对应的 APT 文档元数据类（实现 {@link ApiDocMetadata}）。
   */
  Class<? extends ApiDocMetadata> value();
}
