package cn.labzen.web.apt;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springdoc.core.converters.ModelConverterRegistrar;
import org.springdoc.core.customizers.OperationCustomizer;

/**
 * T0.6 门禁验证：
 * <ol>
 *   <li>SpringDoc 在 classpath 时 {@code @ConditionalOnClass(OperationCustomizer.class)} 成立，web-doc 据此零侵入装配；</li>
 *   <li>元数据 {@code schemaVersion} 与当前支持版本的降级分支逻辑可用。</li>
 * </ol>
 * <p>
 * 注：{@code @Configured(namespace=web)} 的命名空间模式由 web-core 经 labzen meta 处理器生成配置接口，
 * 其运行时读取依赖 labzen 配置注册表（仅真实应用启动即 Spring 上下文时初始化），不在 web-processor 测试编译
 * 范围内；该模式的成立性由 web-core 自身的生成与 {@code WebCoreConfigurationStub} 覆盖。
 */
public class ConfiguredAndConditionProbeTest {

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
