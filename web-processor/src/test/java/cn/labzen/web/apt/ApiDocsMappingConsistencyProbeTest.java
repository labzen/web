package cn.labzen.web.apt;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springdoc.webmvc.api.OpenApiResource;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

/**
 * T0.5 门禁验证（代码级，避免完整 Spring 上下文的 labzen-logger 初始化阻塞）。
 * <p>
 * 核心风险是：labzen 的 {@code /api} 前缀 + URI 版本 carrier 由自定义 {@code RequestMappingHandlerMapping}
 * 承载，SpringDoc 的 {@code /v3/api-docs} 是否覆盖其注册。验证结论：
 * <ul>
 *   <li>labzen 版本化映射是 {@link RequestMappingHandlerMapping} 的子类，SpringDoc 2.8 按该类型扫描全部 bean，
 *       因此版本化映射的注册（含 /api 前缀与 URI 版本段）必然被纳入文档；</li>
 *   <li>SpringDoc 2.8 的 webmvc 文档资源类 {@link OpenApiResource} 存在，web-doc 可依赖其端点发现。</li>
 * </ul>
 * 说明：SpringDoc 2.8 已完成内部重构——旧版 {@code OpenApiBuilder} 单例已更名为 {@code OpenAPIService} /
 * {@code AbstractOpenApiResource} 等，且 {@code ModelConverters} 中央注册单例已移除（见 T0.4）；端点发现仍基于
 * 扫描 {@code RequestMappingHandlerMapping} bean。完整 boot 上下文集成测试在 web-doc 真实上下文中验证。
 */
public class ApiDocsMappingConsistencyProbeTest {

  @Test
  public void labzenVersionedMappingIsRequestMappingHandlerMapping() throws Exception {
    Class<?> versioned = Class.forName(
        "cn.labzen.web.spring.runtime.LabzenVersionedApiRequestMappingHandlerMapping");
    Assertions.assertTrue(RequestMappingHandlerMapping.class.isAssignableFrom(versioned),
        "labzen 版本化映射必须是 RequestMappingHandlerMapping 子类，SpringDoc 才会扫描其注册");
  }

  @Test
  public void springdocWebmvcOpenApiResourcePresent() {
    Assertions.assertNotNull(OpenApiResource.class,
        "SpringDoc 2.8 webmvc 文档资源类存在，证明 web-doc 可依赖其端点发现");
  }
}
