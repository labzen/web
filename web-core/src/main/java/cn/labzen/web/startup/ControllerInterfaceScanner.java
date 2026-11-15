package cn.labzen.web.startup;

import cn.labzen.web.api.annotation.LabzenRestController;
import org.springframework.beans.factory.annotation.AnnotatedBeanDefinition;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.type.AnnotationMetadata;
import org.springframework.util.ClassUtils;

import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Controller 接口扫描器。
 * <p>
 * 以 {@code @LabzenRestController} 为白名单在指定包下发现接口。框架自身的标准接口族未标注该注解，
 * 因此不会被纳入发现结果。
 */
public final class ControllerInterfaceScanner {

  private ControllerInterfaceScanner() {
  }

  /**
   * 扫描指定包下的 Controller 接口
   *
   * @param packages    包路径集合
   * @param classLoader 应用类加载器
   * @return 接口类型集合，保持扫描顺序
   */
  public static Set<Class<?>> scan(Collection<String> packages, ClassLoader classLoader) {
    Set<Class<?>> interfaceTypes = new LinkedHashSet<>();
    if (packages == null || packages.isEmpty()) {
      return interfaceTypes;
    }

    InterfaceCandidateProvider provider = new InterfaceCandidateProvider();
    provider.setResourceLoader(new PathMatchingResourcePatternResolver(classLoader));

    for (String packageName : packages) {
      for (BeanDefinition definition : provider.findCandidateComponents(packageName)) {
        interfaceTypes.add(ClassUtils.resolveClassName(definition.getBeanClassName(), classLoader));
      }
    }
    return interfaceTypes;
  }

  /**
   * 只接受接口的候选组件提供者。
   * <p>
   * 默认实现要求候选类型是具体类，接口会被整体过滤，因此必须覆写候选判定。
   */
  private static final class InterfaceCandidateProvider extends ClassPathScanningCandidateComponentProvider {

    private InterfaceCandidateProvider() {
      super(false);
      addIncludeFilter(new AnnotationTypeFilter(LabzenRestController.class));
    }

    @Override
    protected boolean isCandidateComponent(AnnotatedBeanDefinition definition) {
      AnnotationMetadata metadata = definition.getMetadata();
      return metadata.isIndependent() && metadata.isInterface();
    }
  }
}
