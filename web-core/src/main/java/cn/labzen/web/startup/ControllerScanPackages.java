package cn.labzen.web.startup;

import cn.labzen.web.meta.WebCoreConfiguration;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.autoconfigure.AutoConfigurationPackages;

import java.util.Arrays;
import java.util.List;

/**
 * Controller 接口扫描包解析。
 * <p>
 * 优先使用 {@code web.core.controller.scan-packages} 配置的多个包路径；未配置时以应用主类所在包为根。
 */
public final class ControllerScanPackages {

  private ControllerScanPackages() {
  }

  /**
   * 解析实际使用的扫描包
   *
   * @param configuration 运行时配置
   * @param beanFactory   Bean 工厂，用于取得应用主类所在包
   * @return 包路径列表，无法解析时为空列表
   */
  public static List<String> resolve(WebCoreConfiguration configuration,
                                     ConfigurableListableBeanFactory beanFactory) {
    List<String> configured = split(configuration.controllerScanPackages());
    if (!configured.isEmpty()) {
      return configured;
    }
    try {
      List<String> packages = AutoConfigurationPackages.get(beanFactory);
      return packages == null ? List.of() : packages;
    } catch (RuntimeException e) {
      // 未注册自动配置包时无法确定扫描根，退化为不扫描
      return List.of();
    }
  }

  /**
   * 按英文逗号切分包路径
   *
   * @param scanPackages 配置值
   * @return 去空白后的包路径列表
   */
  public static List<String> split(String scanPackages) {
    if (scanPackages == null || scanPackages.isBlank()) {
      return List.of();
    }
    return Arrays.stream(scanPackages.split(","))
                 .map(String::trim)
                 .filter(packageName -> !packageName.isEmpty())
                 .toList();
  }
}
