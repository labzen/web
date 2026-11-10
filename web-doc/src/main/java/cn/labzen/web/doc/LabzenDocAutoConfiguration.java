package cn.labzen.web.doc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;

/**
 * web-doc 自动装配。
 * <p>
 * 关键前提（T0.4 验证）：仅在 SpringDoc 位于 classpath（{@link OperationCustomizer} 可解析）时装载，
 * 故业务应用未引入 SpringDoc 时本模块零影响。所有 Bean 再经 {@code web.doc.enabled}（默认 true）二次门控。
 * <p>
 * 各定制器均为 Spring Bean，被 SpringDoc 自动收集：
 * <ul>
 *   <li>{@link WebDocModelConverter} / {@link LabzenOperationCustomizer}：经 SpringDoc 的转换器链与定制器集合自动生效；</li>
 *   <li>{@link LabzenGlobalOpenApiCustomizer} / {@link LabzenServerBaseUrlCustomizer}：SpringDoc 在构建 OpenAPI 时调用。</li>
 * </ul>
 */
@AutoConfiguration
@ConditionalOnClass(OperationCustomizer.class)
@ConditionalOnProperty(name = "web.doc.enabled", havingValue = "true", matchIfMissing = true)
public class LabzenDocAutoConfiguration {

  private static final Logger log = LoggerFactory.getLogger(LabzenDocAutoConfiguration.class);

  @Bean
  public WebDocConfiguration webDocConfiguration() {
    return new WebDocConfiguration();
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
  public WebDocModelConverter webDocModelConverter(MetadataRepository repository,
                                                  WebDocConfiguration configuration, WebDocMerger merger) {
    log.info("web-doc 已装配：检测到 SpringDoc，mismatch-policy={}, merge-policy={}",
        configuration.getMismatchPolicy(), configuration.getMergePolicy());
    return new WebDocModelConverter(repository, configuration, merger);
  }

  @Bean
  public LabzenOperationCustomizer labzenOperationCustomizer(MetadataRepository repository,
                                                           WebDocMerger merger,
                                                           WebDocConfiguration configuration,
                                                           MismatchPolicyResolver mismatchResolver) {
    return new LabzenOperationCustomizer(repository, merger, configuration, mismatchResolver);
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
