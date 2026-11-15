package cn.labzen.web.startup;

import cn.labzen.logger.Loggers;
import cn.labzen.logger.kernel.LabzenLogger;
import cn.labzen.logger.kernel.enums.Status;
import cn.labzen.web.api.annotation.LabzenRestController;
import cn.labzen.web.meta.ControllerImplementMode;
import cn.labzen.web.meta.WebCoreConfiguration;
import cn.labzen.web.startup.model.ControllerContract;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.BeanDefinitionRegistry;
import org.springframework.beans.factory.support.RootBeanDefinition;
import org.springframework.core.annotation.AnnotatedElementUtils;

import java.util.List;
import java.util.Set;

import static cn.labzen.web.api.definition.Constants.LOGGER_SCENE_WEB_INIT;

/**
 * Controller 接口的启动期实现注册器。
 * <p>
 * 发现业务 Controller 接口，产出实现物并以接口简单名首字母小写作为 Bean 名注册进容器。
 * 单个接口失败只告警并跳过，其余接口继续处理。
 */
public final class ControllerBeanRegistrar {

  private static final LabzenLogger LOGGER = Loggers.getLogger(ControllerBeanRegistrar.class);

  private ControllerBeanRegistrar() {
  }

  /**
   * 发现并注册业务 Controller 接口的实现物
   *
   * @param configuration 运行时配置
   * @param registry      Bean 定义注册表
   * @return 成功注册的接口数量
   */
  public static int register(WebCoreConfiguration configuration, BeanDefinitionRegistry registry) {
    return register(configuration, registry, LOGGER);
  }

  static int register(WebCoreConfiguration configuration, BeanDefinitionRegistry registry, LabzenLogger logger) {
    if (!configuration.enableStartupInitialize()) {
      return 0;
    }
    if (!(registry instanceof ConfigurableListableBeanFactory beanFactory)) {
      logger.atWarn()
            .scene(LOGGER_SCENE_WEB_INIT)
            .status(Status.FIXME)
            .log("无法取得 Bean 工厂，跳过 Controller 接口的启动期实现");
      return 0;
    }

    List<String> packages = ControllerScanPackages.resolve(configuration, beanFactory);
    if (packages.isEmpty()) {
      logger.atWarn()
            .scene(LOGGER_SCENE_WEB_INIT)
            .status(Status.FIXME)
            .log("未配置扫描包且无法确定应用主包，跳过 Controller 接口的启动期实现");
      return 0;
    }

    ClassLoader classLoader = (beanFactory.getBeanClassLoader() != null)
        ? beanFactory.getBeanClassLoader()
        : ControllerBeanRegistrar.class.getClassLoader();
    Set<Class<?>> interfaces = ControllerInterfaceScanner.scan(packages, classLoader);
    if (interfaces.isEmpty()) {
      return 0;
    }

    GeneratedArtifactDumper dumper = GeneratedArtifactDumper.of(configuration.controllerDumpGeneratedClass());
    int implemented = 0;
    for (Class<?> interfaceType : interfaces) {
      if (implement(configuration, beanFactory, registry, interfaceType, dumper, logger)) {
        implemented++;
      }
    }

    logger.atInfo()
          .scene(LOGGER_SCENE_WEB_INIT)
          .status(Status.IMPORTANT)
          .log("已完成 {} 个 Controller 接口的启动期实现，扫描包：{}", implemented, String.join(", ", packages));
    return implemented;
  }

  private static boolean implement(WebCoreConfiguration configuration,
                                   ConfigurableListableBeanFactory beanFactory,
                                   BeanDefinitionRegistry registry,
                                   Class<?> interfaceType,
                                   GeneratedArtifactDumper dumper,
                                   LabzenLogger logger) {
    ControllerContract contract;
    try {
      contract = ControllerContractResolver.resolve(interfaceType, serviceBeanName(interfaceType));
    } catch (ControllerContractException e) {
      if (configuration.controllerStrictValidation()) {
        throw e;
      }
      logger.atWarn()
            .scene(LOGGER_SCENE_WEB_INIT)
            .status(Status.FIXME)
            .setCause(e)
            .log("Controller 接口建模失败，已跳过：{}", interfaceType.getName());
      return false;
    }

    String beanName = contract.beanName();
    if (registry.containsBeanDefinition(beanName)) {
      logger.atWarn()
            .scene(LOGGER_SCENE_WEB_INIT)
            .status(Status.FIXME)
            .log("Bean 名 [{}] 已被占用，跳过 Controller 接口的启动期实现：{}", beanName, interfaceType.getName());
      return false;
    }

    try {
      registry.registerBeanDefinition(beanName, materialize(configuration, contract, beanFactory, dumper));
      return true;
    } catch (Exception | LinkageError e) {
      logger.atWarn()
            .scene(LOGGER_SCENE_WEB_INIT)
            .status(Status.FAILED)
            .setCause(e)
            .log("Controller 接口实现失败，已跳过：{}", interfaceType.getName());
      return false;
    }
  }

  private static RootBeanDefinition materialize(WebCoreConfiguration configuration,
                                               ControllerContract contract,
                                               ConfigurableListableBeanFactory beanFactory,
                                               GeneratedArtifactDumper dumper) {
    ControllerImplementMode mode = configuration.controllerImplementMode();
    if (mode == null) {
      mode = ProxyControllerStrategy.mode();
    }
    return switch (mode) {
      case SUBCLASS -> SubclassControllerStrategy.materialize(contract,
                                                              beanFactory,
                                                              configuration.controllerImplementClassSuffix(),
                                                              dumper);
      case PROXY -> ProxyControllerStrategy.materialize(contract, beanFactory, dumper);
    };
  }

  private static String serviceBeanName(Class<?> interfaceType) {
    LabzenRestController annotation = AnnotatedElementUtils.findMergedAnnotation(interfaceType,
                                                                               LabzenRestController.class);
    return (annotation == null) ? "" : annotation.serviceBeanName();
  }
}
