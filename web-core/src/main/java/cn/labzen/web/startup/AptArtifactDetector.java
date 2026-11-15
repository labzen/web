package cn.labzen.web.startup;

import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.core.io.support.ResourcePatternResolver;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * 编译期生成的 Controller 实现产物探测器。
 * <p>
 * 判据分两级：
 * <ul>
 *   <li>主判据：{@code META-INF/labzen/*.meta.json} 的存在，它是编译期元数据生成的独有产物；</li>
 *   <li>辅判据：指定包路径下以 {@code ControllerDoc} 结尾的类，它是编译期文档元数据生成的独有产物。</li>
 * </ul>
 * 判据全部基于资源匹配，不加载类，因此可在容器刷新之前的任何阶段执行。
 */
public final class AptArtifactDetector {

  private static final String META_JSON_PATTERN = "classpath*:META-INF/labzen/*.meta.json";

  private static final String DOC_CLASS_NAME_SUFFIX = "ControllerDoc.class";

  private AptArtifactDetector() {
  }

  /**
   * 以类加载器为基准探测产物
   *
   * @param classLoader  应用类加载器
   * @param scanPackages 英文逗号分隔的扫描包路径，为空时只执行主判据
   * @return 命中清单，未命中时为空列表
   */
  public static List<String> detect(ClassLoader classLoader, String scanPackages) {
    return detect(new PathMatchingResourcePatternResolver(classLoader), scanPackages);
  }

  /**
   * 以资源解析器为基准探测产物
   *
   * @param resolver     资源解析器
   * @param scanPackages 英文逗号分隔的扫描包路径，为空时只执行主判据
   * @return 命中清单，未命中时为空列表
   */
  public static List<String> detect(ResourcePatternResolver resolver, String scanPackages) {
    List<String> hits = new ArrayList<>();
    collect(resolver, META_JSON_PATTERN, hits);
    for (String packageName : splitPackages(scanPackages)) {
      String pattern = "classpath*:" + packageName.replace('.', '/') + "/**/*" + DOC_CLASS_NAME_SUFFIX;
      collect(resolver, pattern, hits);
    }
    return hits;
  }

  private static void collect(ResourcePatternResolver resolver, String pattern, List<String> hits) {
    try {
      for (Resource resource : resolver.getResources(pattern)) {
        hits.add(resource.getDescription());
      }
    } catch (IOException e) {
      // 资源匹配失败不阻断启动，缺失的判据由另一级判据覆盖
    }
  }

  private static List<String> splitPackages(String scanPackages) {
    if (scanPackages == null || scanPackages.isBlank()) {
      return List.of();
    }
    return Arrays.stream(scanPackages.split(","))
                 .map(String::trim)
                 .filter(packageName -> !packageName.isEmpty())
                 .toList();
  }
}
