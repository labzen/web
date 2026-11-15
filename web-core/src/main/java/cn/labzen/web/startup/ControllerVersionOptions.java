package cn.labzen.web.startup;

import cn.labzen.web.api.definition.APIVersionCarrier;
import cn.labzen.web.meta.WebCoreConfiguration;

/**
 * API 版本映射选项。
 * <p>
 * 由运行时配置换算而来，供映射解析阶段直接使用，不依赖配置通道的可用性。
 *
 * @param enabled     是否启用版本控制
 * @param carrier     版本落型
 * @param prefix      URI 落型的版本前缀，默认 v
 * @param baseVersion 未标注 {@code @MappingVersion} 时的版本号
 * @param headerVnd   HEADER 落型的 vnd 名称
 * @param paramName   PARAMETER 落型的参数名
 */
public record ControllerVersionOptions(boolean enabled,
                                       APIVersionCarrier carrier,
                                       String prefix,
                                       int baseVersion,
                                       String headerVnd,
                                       String paramName) {

  /**
   * 从运行时配置读取版本映射选项
   */
  public static ControllerVersionOptions from(WebCoreConfiguration configuration) {
    return new ControllerVersionOptions(configuration.controllerVersionEnabled(),
                                        configuration.apiVersionCarrier(),
                                        configuration.apiVersionPrefix(),
                                        configuration.controllerVersionBase(),
                                        configuration.controllerVersionHeaderVnd(),
                                        configuration.controllerVersionParam());
  }

  /**
   * 是否需要把版本落到请求映射上
   */
  public boolean active() {
    return enabled && carrier != null && carrier != APIVersionCarrier.DISABLE;
  }
}
