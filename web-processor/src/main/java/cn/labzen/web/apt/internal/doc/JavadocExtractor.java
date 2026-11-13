package cn.labzen.web.apt.internal.doc;

import com.sun.source.util.DocTrees;
import com.sun.source.util.TreePath;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;

/**
 * Javadoc 抽取器。
 * <p>
 * 基于 JDK 21 的 {@link DocTrees}（{@code DocTrees.instance(processingEnv)}）从源码元素抽取注释正文。
 * 由于 {@code DocTrees.getDocComment(Element)} 在 JDK 23+ 才提供，21 下须经 {@link DocTrees#getPath(Element)}
 * → {@link DocTrees#getDocComment(TreePath)} 获取。抽取后把行首标记、块标签、内联标签与 HTML 标记转成纯文本。
 */
public final class JavadocExtractor {

  private final DocTrees trees;

  public JavadocExtractor(ProcessingEnvironment processingEnv) {
    this.trees = DocTrees.instance(processingEnv);
  }

  /**
   * 抽取元素（Controller 接口 / 方法 / 字段 / 枚举常量）的 Javadoc 描述；无注释时返回空字符串。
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
   * 清洗注释：去行首标记、跳过块标签行、把内联标签与 HTML 标记转为纯文本，合并为单行。
   */
  static String clean(String raw) {
    StringBuilder sb = new StringBuilder();
    for (String line : raw.split("\n", -1)) {
      String trimmed = line.trim();
      if (trimmed.startsWith("*")) {
        trimmed = trimmed.substring(1).trim();
      }
      if (trimmed.isEmpty() || isBlockTag(trimmed)) {
        continue;
      }
      String text = toPlainText(trimmed);
      if (!text.isEmpty()) {
        if (sb.length() > 0) {
          sb.append(' ');
        }
        sb.append(text);
      }
    }
    return sb.toString().trim();
  }

  private static boolean isBlockTag(String line) {
    return line.startsWith("@param") || line.startsWith("@return") || line.startsWith("@throws")
        || line.startsWith("@exception") || line.startsWith("@since") || line.startsWith("@see")
        || line.startsWith("@deprecated") || line.startsWith("@author") || line.startsWith("@version");
  }

  private static String toPlainText(String line) {
    String text = line;
    text = text.replaceAll("\\{@(?:code|literal)\\s+([^}]*)}", "$1");
    text = text.replaceAll("\\{@link\\s+[^}\\s]+\\s+([^}]*)}", "$1");
    text = text.replaceAll("\\{@link\\s+([^}]*)}", "$1");
    text = text.replaceAll("\\{@\\w+\\s*([^}]*)}", "$1");
    text = text.replaceAll("(?i)</?(?:p|br)(?:\\s[^>]*)?/?>", " ");
    text = text.replaceAll("(?i)<li(?:\\s[^>]*)?/?>", " · ");
    text = text.replaceAll(
        "(?i)</?(?:b|i|em|strong|h[1-6]|pre|ol|ul|li|a|code|tt|blockquote|table|tr|td|th)(?:\\s[^>]*)?/?>", "");
    text = text.replace("&lt;", "<").replace("&gt;", ">")
        .replace("&quot;", "\"").replace("&nbsp;", " ").replace("&amp;", "&");
    return text.replaceAll("\\s{2,}", " ").trim();
  }
}
