package cn.labzen.web.startup;

import cn.labzen.web.meta.ControllerImplementMode;
import cn.labzen.web.startup.model.ControllerContract;
import net.bytebuddy.ByteBuddy;
import net.bytebuddy.dynamic.DynamicType;
import net.bytebuddy.dynamic.loading.ClassLoadingStrategy;
import net.bytebuddy.implementation.InvocationHandlerAdapter;
import net.bytebuddy.matcher.ElementMatchers;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;

import java.lang.invoke.MethodHandles;
import java.lang.reflect.InvocationHandler;

/**
 * 基于 ByteBuddy 子类的 Controller 实现策略。
 * <p>
 * 生成类名为 {@code <接口全限定名><suffix>}，与接口同包，实现接口方法后把调用委派给与
 * {@code PROXY} 模式同一个方法分派处理器；不复制任何注解。
 */
public final class SubclassControllerStrategy {

  private static final String DEFAULT_SUFFIX = "Impl";

  private SubclassControllerStrategy() {
  }

  public static ControllerImplementMode mode() {
    return ControllerImplementMode.SUBCLASS;
  }

  /**
   * 生成类全名
   *
   * @param interfaceType Controller 接口
   * @param suffix        类名后缀，为空时使用 {@code Impl}
   */
  public static String className(Class<?> interfaceType, String suffix) {
    String resolved = (suffix == null || suffix.isBlank()) ? DEFAULT_SUFFIX : suffix.trim();
    return interfaceType.getName() + resolved;
  }

  /**
   * 产出可注册进容器的 Bean 定义
   *
   * @param contract    接口契约
   * @param beanFactory Bean 工厂，供生成类在调用期解析业务服务
   * @param suffix      类名后缀
   * @param dumper      诊断产物导出器
   * @return Bean 定义，Bean 类型为生成的子类
   */
  public static RootBeanDefinition materialize(ControllerContract contract,
                                               ConfigurableListableBeanFactory beanFactory,
                                               String suffix,
                                               GeneratedArtifactDumper dumper) {
    return new RootBeanDefinition(createSubclass(contract, beanFactory, suffix, dumper));
  }

  /**
   * 生成并加载实现接口的子类
   *
   * @param contract    接口契约
   * @param beanFactory Bean 工厂
   * @param suffix      类名后缀
   * @param dumper      诊断产物导出器
   * @return 生成类
   */
  public static Class<?> createSubclass(ControllerContract contract,
                                        ConfigurableListableBeanFactory beanFactory,
                                        String suffix,
                                        GeneratedArtifactDumper dumper) {
    Class<?> interfaceType = contract.interfaceType();
    String className = className(interfaceType, suffix);
    InvocationHandler handler = new ControllerInvocationHandler(contract, beanFactory);

    DynamicType.Unloaded<?> unloaded = new ByteBuddy().subclass(Object.class)
                                                      .implement(interfaceType)
                                                      .name(className)
                                                      .method(ElementMatchers.any())
                                                      .intercept(InvocationHandlerAdapter.of(handler))
                                                      .make();
    dumper.dumpClass(className, unloaded.getBytes());

    return unloaded.load(classLoader(interfaceType), loadingStrategy(interfaceType)).getLoaded();
  }

  private static ClassLoader classLoader(Class<?> interfaceType) {
    ClassLoader classLoader = interfaceType.getClassLoader();
    return (classLoader != null) ? classLoader : SubclassControllerStrategy.class.getClassLoader();
  }

  /**
   * 优先在接口所在的包与类加载器中定义生成类；包不可开放时退回独立类加载器
   */
  private static ClassLoadingStrategy<ClassLoader> loadingStrategy(Class<?> interfaceType) {
    try {
      return ClassLoadingStrategy.UsingLookup.of(MethodHandles.privateLookupIn(interfaceType,
                                                                               MethodHandles.lookup()));
    } catch (IllegalAccessException | RuntimeException e) {
      return ClassLoadingStrategy.Default.WRAPPER;
    }
  }
}
