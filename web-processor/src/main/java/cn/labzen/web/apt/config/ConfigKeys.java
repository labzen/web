package cn.labzen.web.apt.config;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

/**
 * APT 处理器配置项枚举
 * <p>
 * 定义所有支持的配置项，配置值对应 labzen.web.config 文件中的 key。
 */
@Getter
@RequiredArgsConstructor
public enum ConfigKeys {

  /**
   * 注解 cn.labzen.web.api.annotation.LabzenController 的 Controller 接口，生成的实现类名后缀，默认 Impl
   */
  CLASS_NAME_SUFFIX("processor.class-name-suffix"),

  /**
   * API 版本控制，version 的位置，可选 DISABLE, HEADER（默认）, URI, PARAM
   * <p>
   * 参考 cn.labzen.web.api.definition.APIVersionCarrier 枚举类
   * <li> DISABLE - 禁用版本控制！
   * <li> HEADER - 通过请求头部信息 Accept: 来传递请求 API 的版本信息，例如：'Accept: application/vnd.app.v1+json'
   * <li> URI - 通过 API 的请求地址前置版本信息，例如 'https://www.app.com/v1/login'
   * <li> PARAMETER - 通过请求 API 时，使用参数来传递版本信息，例如 'https://www.app.com/login?version=v1'
   */
  API_VERSION_CARRIER("processor.api-version.carrier"),
  /**
   * API 版本控制的版本前缀，默认小写 v
   */
  API_VERSION_PREFIX("processor.api-version.prefix"),
  /**
   * API 版本控制的基础版本，默认从 1 开始
   */
  API_VERSION_BASED("processor.api-version.based"),
  /**
   * API 版本控制的名称，当 processor.api-version.carrier 为 HEADER 时有效，默认 app
   */
  API_VERSION_HEADER_VND("processor.api-version.header-vnd"),
  /**
   * API 版本控制的名称，当 processor.api-version.carrier 为 PARAM 时有效，默认 version
   */
  API_VERSION_PARAMETER_NAME("processor.api-version.parameter-name"),

  /**
   * 标准资源入参（{@code @ResourceBody} 标注的参数）在生成的 Controller 实现类中的绑定方式，可选 FORM（默认）、JSON
   * <p>
   * <li> FORM - 生成为 @ModelAttribute，使用 application/x-www-form-urlencoded 或 query 传递
   * <li> JSON - 生成为 @RequestBody，使用 application/json 传递
   */
  RESOURCE_BINDING("processor.resource-binding"),

  /**
   * 标准资源入参（{@code @ResourceBody} 标注的参数）在 JSON 绑定下遇到"空请求体"时的处理方式，可选 REJECT（默认）、ALLOW
   * <p>
   * <li> REJECT - 生成为 @RequestBody，空请求体或字面量 null 请求体由框架按 400 处理
   * <li> ALLOW  - 生成为 @RequestBody(required = false)，空请求体时以资源类型的空实例兜底，与表单模式语义对齐
   */
  RESOURCE_BODY_EMPTY("processor.resource-body.empty"),

  /**
   * 是否启用 APT 文档元数据生成（生成 {@code <Name>ControllerDoc} 元数据类并向 Impl 注入 {@code @LabzenApiDoc}），默认开启
   */
  DOC_ENABLED("processor.doc.enabled");

  private final String value;
}
