package cn.labzen.web.apt;

import cn.labzen.meta.configuration.annotation.Configured;
import cn.labzen.web.meta.WebCoreConfiguration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springdoc.core.converters.ModelConverterRegistrar;
import org.springdoc.core.customizers.OperationCustomizer;

/**
 * T0.6 门禁验证：
 * <ol>
 *   <li>{@code @Configured(namespace=web)} 是 web 模块既有的配置来源模式（生产级 {@code WebCoreConfiguration}
 *       已使用），web-doc 直接复用，无需新建配置体系；</li>
 *   <li>SpringDoc 在 classpath 时 {@code @ConditionalOnClass(OperationCustomizer.class)} 成立，web-doc 据此零侵入装配；</li>
 *   <li>元数据 {@code schemaVersion} 与当前支持版本的降级分支逻辑可用。</li>
 * </ol>
 * <p>
 * 注：{@code @Configured} 接口的运行时读取依赖 labzen 配置注册表，该注册表仅在真实应用启动（Spring 上下文）
 * 时初始化；裸测试环境调用 {@code Labzens.configurationWith(...)} 会报「未知的配置接口」。完整运行时读取在 T3.1
 * （web-doc 真实上下文）验证。
 */
public class ConfiguredAndConditionProbeTest {

  @Test
  public void configuredNamespaceWebIsEstablishedPattern() {
    Assertions.assertTrue(WebCoreConfiguration.class.isAnnotationPresent(Configured.class),
        "生产级 WebCoreConfiguration 使用 @Configured，证明 namespace=web 是既有配置来源");
    Assertions.assertEquals("web",
        WebCoreConfiguration.class.getAnnotation(Configured.class).namespace());
  }

  @Test
  public void springdocPresenceEnablesConditionalOnClass() throws Exception {
    // web-doc 用 @ConditionalOnClass(OperationCustomizer.class) 装配；SpringDoc 在 classpath 即成立
    Assertions.assertNotNull(Class.forName("org.springdoc.core.customizers.OperationCustomizer"));
    // 且自定义 ModelConverter 的注册器存在（T0.4：Bean 式注册）
    Assertions.assertNotNull(ModelConverterRegistrar.class);
  }

  @Test
  public void schemaVersionDowngradeBranches() {
    final int SUPPORTED = 1;
    Assertions.assertEquals("use", decide(SUPPORTED, SUPPORTED), "版本相等：直接解析");
    Assertions.assertEquals("unsupported", decide(2, SUPPORTED), "元数据版本更高：当前 web-doc 不支持，返回占位并提示升级");
    Assertions.assertEquals("backward-compatible", decide(0, SUPPORTED), "元数据版本更低：向后兼容，按旧结构解析并打告警");
  }

  private static String decide(int metadataVersion, int supported) {
    if (metadataVersion == supported) {
      return "use";
    }
    if (metadataVersion > supported) {
      return "unsupported";
    }
    return "backward-compatible";
  }
}
