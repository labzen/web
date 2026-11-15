package cn.labzen.web.doc.spring;

import cn.labzen.logger.Loggers;
import cn.labzen.logger.kernel.LabzenLogger;
import cn.labzen.logger.kernel.enums.Status;
import cn.labzen.web.doc.ApiDocMetadataResolver;
import cn.labzen.web.doc.MetadataRepository;
import cn.labzen.web.doc.MismatchPolicyResolver;
import cn.labzen.web.doc.WebDocMerger;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.boot.autoconfigure.AutoConfigureBefore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;

import static cn.labzen.web.api.definition.Constants.LOGGER_SCENE_WEB_INIT;

/**
 * web-doc 自动装配。
 * <p>
 * 仅在 SpringDoc 位于 classpath（{@link OperationCustomizer} 可解析）时装载，
 * 业务应用未引入 SpringDoc 时本模块零影响。所有 Bean 再经 {@code web.doc.enabled}（默认 true）二次门控。
 * <p>
 * 必须在 SpringDoc 的 {@code SpringDocConfiguration} 之前执行：{@code ModelConverterRegistrar} 在其内部以
 * {@code SmartInitializingSingleton} 收集所有 {@code ModelConverter} Bean 注册进 SpringDoc 的转换链；若 web-doc 晚于它，
 * {@link WebDocModelConverter} 将无法进入转换链，字段级中文 / 枚举释义 / 约束就不会合并进 OpenAPI。
 * <p>
 * 各定制器均为 Spring Bean，被 SpringDoc 自动收集：
 * <ul>
 *   <li>{@link WebDocModelConverter} / {@link LabzenOperationCustomizer}：经 SpringDoc 的转换器链与定制器集合自动生效；</li>
 *   <li>{@link LabzenGlobalOpenApiCustomizer} / {@link LabzenServerBaseUrlCustomizer}：SpringDoc 在构建 OpenAPI 时调用。</li>
 * </ul>
 */
@ConditionalOnClass(OperationCustomizer.class)
@ConditionalOnProperty(name = "web.doc.enabled", havingValue = "true", matchIfMissing = true)
@AutoConfigureBefore(name = "org.springdoc.core.configuration.SpringDocConfiguration")
public class LabzenDocAutoConfiguration {

  private final LabzenLogger logger = Loggers.getLogger(LabzenDocAutoConfiguration.class);

  @Bean
  public WebDocProperties webDocConfiguration() {
    return new WebDocProperties();
  }

  @Bean
  public ApiDocMetadataResolver apiDocMetadataResolver() {
    return new ApiDocMetadataResolver();
  }

  @Bean
  public MetadataRepository metadataRepository(ApiDocMetadataResolver resolver, ApplicationContext applicationContext) {
    return new MetadataRepository(resolver, applicationContext);
  }

  @Bean
  public WebDocMerger webDocMerger() {
    return new WebDocMerger();
  }

  @Bean
  public MismatchPolicyResolver mismatchPolicyResolver() {
    return new MismatchPolicyResolver();
  }

  @Bean
  @Order(Ordered.HIGHEST_PRECEDENCE)
  public WebDocModelConverter webDocModelConverter(MetadataRepository repository,
                                                  WebDocProperties configuration, WebDocMerger merger) {
    logger.atInfo()
          .status(Status.IMPORTANT)
          .scene(LOGGER_SCENE_WEB_INIT)
          .log("web-doc 已装配：检测到 SpringDoc，mismatch-policy={}, merge-policy={}",
              configuration.getMismatchPolicy(), configuration.getMergePolicy());
    return new WebDocModelConverter(repository, configuration, merger);
  }

  @Bean
  public LabzenOperationCustomizer labzenOperationCustomizer(MetadataRepository repository,
                                                           WebDocMerger merger,
                                                           WebDocProperties configuration,
                                                           MismatchPolicyResolver mismatchResolver) {
    return new LabzenOperationCustomizer(repository, merger, configuration, mismatchResolver);
  }

  @Bean
  public StandardEndpointOperationCustomizer standardEndpointOperationCustomizer() {
    return new StandardEndpointOperationCustomizer();
  }

  @Bean
  public LabzenGlobalOpenApiCustomizer labzenGlobalOpenApiCustomizer() {
    return new LabzenGlobalOpenApiCustomizer();
  }

  @Bean
  public LabzenServerBaseUrlCustomizer labzenServerBaseUrlCustomizer(Environment environment) {
    return new LabzenServerBaseUrlCustomizer(environment);
  }
}
