package cn.labzen.web.startup;

import cn.labzen.web.meta.WebCoreConfiguration;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;

import java.util.List;
import java.util.Optional;

/**
 * 启动前预检。
 * <p>
 * 在容器刷新之前判断 classpath 上是否存在编译期生成的 Controller 实现产物。当启动期处理开启且命中产物时，
 * 返回包含完整清单与处置建议的冲突消息，由调用方输出日志并终止启动。
 */
public final class ControllerStartupPrecheck {

  private ControllerStartupPrecheck() {
  }

  /**
   * 以类加载器为基准执行预检
   *
   * @param configuration 运行时配置
   * @param classLoader   应用类加载器
   * @return 冲突消息；启动期处理关闭或未命中产物时为空
   */
  public static Optional<String> detectConflict(WebCoreConfiguration configuration, ClassLoader classLoader) {
    return detectConflict(configuration, new PathMatchingResourcePatternResolver(classLoader));
  }

  /**
   * 以资源解析器为基准执行预检
   *
   * @param configuration 运行时配置
   * @param resolver      资源解析器
   * @return 冲突消息；启动期处理关闭或未命中产物时为空
   */
  public static Optional<String> detectConflict(WebCoreConfiguration configuration,
                                                ResourcePatternResolver resolver) {
    if (!configuration.enableStartupInitialize()) {
      return Optional.empty();
    }

    List<String> artifacts = AptArtifactDetector.detect(resolver, configuration.controllerScanPackages());
    if (artifacts.isEmpty()) {
      return Optional.empty();
    }

    return Optional.of(buildMessage(artifacts));
  }

  private static String buildMessage(List<String> artifacts) {
    return "检测到 web-processor 已生成的 Controller 实现产物（" + artifacts.size() + " 项）："
        + String.join("；", artifacts)
        + "。当前 web.core.controller.enable-startup-initialize=true，编译期与启动期两套实现会映射同一 URL，启动终止。"
        + "请移除业务方构建中的 web-processor 条目并清理残留产物，或将 enable-startup-initialize 置为 false。";
  }
}
