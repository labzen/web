package cn.labzen.web.apt.internal.doc;

import com.sun.source.util.DocTrees;
import com.sun.source.util.TreePath;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;

/**
 * T2.3 Javadoc 抽取器。
 * <p>
 * 基于 JDK 21 的 {@link DocTrees}（{@code DocTrees.instance(processingEnv)}）从源码元素抽取注释正文。
 * 由于 {@code DocTrees.getDocComment(Element)} 在 JDK 23+ 才提供，21 下须经 {@link DocTrees#getPath(Element)}
 * → {@link DocTrees#getDocComment(TreePath)} 获取。抽取后做轻量清洗：去除每行前导 {@code *}、多余空白，
 * 保留中文描述文本（HTML 标签的深度清洗在后续迭代完善）。
 */
public final class JavadocExtractor {

  private final DocTrees trees;

  public JavadocExtractor(ProcessingEnvironment processingEnv) {
    this.trees = DocTrees.instance(processingEnv);
  }

  /**
   * 抽取元素（Controller 接口 / 方法 / 字段）的 Javadoc 描述；无注释时返回空字符串。
   */
  public String extract(Element element) {
    if (element == null) {
      return "";
    }
    TreePath path = trees.getPath(element);
    if (path == null) {
      return "";
    }
    String raw = trees.getDocComment(path);
    return raw == null ? "" : clean(raw);
  }

  /**
   * 轻量清洗：按行去除前导 {@code *} 与空白，过滤空行后合并为单行（保留原换行语义以空格替代）。
   */
  private static String clean(String raw) {
    StringBuilder sb = new StringBuilder();
    for (String line : raw.split("\n", -1)) {
      String trimmed = line.trim();
      if (trimmed.startsWith("*")) {
        trimmed = trimmed.substring(1).trim();
      }
      if (trimmed.isEmpty()) {
        continue;
      }
      if (sb.length() > 0) {
        sb.append(' ');
      }
      sb.append(trimmed);
    }
    return sb.toString().trim();
  }
}
