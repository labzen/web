package cn.labzen.web.startup;

import cn.labzen.web.meta.ControllerImplementMode;
import cn.labzen.web.startup.model.ControllerContract;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;

import java.lang.reflect.Proxy;

/**
 * 基于 JDK 动态代理的 Controller 实现策略。
 * <p>
 * 代理类只承担方法转发，不复制任何注解：端点语义由接口方法在映射解析阶段读取。
 */
public final class ProxyControllerStrategy {

  private ProxyControllerStrategy() {
  }

  public static ControllerImplementMode mode() {
    return ControllerImplementMode.PROXY;
  }

  /**
   * 产出可注册进容器的 Bean 定义
   * <p>
   * Bean 类型声明为 Controller 接口，容器在实例化之前即可按类型识别该 Controller。
   *
   * @param contract    接口契约
   * @param beanFactory Bean 工厂，供代理在调用期解析业务服务
   * @return Bean 定义
   */
  public static RootBeanDefinition materialize(ControllerContract contract,
                                               ConfigurableListableBeanFactory beanFactory) {
    return materialize(contract, beanFactory, GeneratedArtifactDumper.disabled());
  }

  /**
   * 产出可注册进容器的 Bean 定义，并按需导出接口契约
   *
   * @param contract    接口契约
   * @param beanFactory Bean 工厂
   * @param dumper      诊断产物导出器
   * @return Bean 定义
   */
  public static RootBeanDefinition materialize(ControllerContract contract,
                                               ConfigurableListableBeanFactory beanFactory,
                                               GeneratedArtifactDumper dumper) {
    dumper.dumpContract(contract);

    RootBeanDefinition definition = new RootBeanDefinition(contract.interfaceType());
    definition.setInstanceSupplier(() -> createProxy(contract, beanFactory));
    return definition;
  }

  /**
   * 创建代理实例
   *
   * @param contract    接口契约
   * @param beanFactory Bean 工厂
   * @return 实现 Controller 接口的代理对象
   */
  public static Object createProxy(ControllerContract contract, ConfigurableListableBeanFactory beanFactory) {
    Class<?> interfaceType = contract.interfaceType();
    return Proxy.newProxyInstance(interfaceType.getClassLoader(),
                                  new Class<?>[]{interfaceType},
                                  new ControllerInvocationHandler(contract, beanFactory));
  }
}
