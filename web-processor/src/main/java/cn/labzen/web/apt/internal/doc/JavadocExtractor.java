package cn.labzen.web.apt.internal.doc;

import com.sun.source.util.DocTrees;
import com.sun.source.util.TreePath;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Element;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Javadoc 抽取器。
 * <p>
 * 基于 JDK 21 的 {@link DocTrees}（{@code DocTrees.instance(processingEnv)}）从源码元素抽取注释正文。
 * 由于 {@code DocTrees.getDocComment(Element)} 在 JDK 23+ 才提供，21 下须经 {@link DocTrees#getPath(Element)}
 * → {@link DocTrees#getDocComment(TreePath)} 获取。抽取后把行首标记、块标签、内联标签与 HTML 标记转成纯文本。
 * <p>
 * 编译器不提供 Tree API 时抽取结果为空字符串，注释只是文档的补充信息，缺失不影响代码生成。
 */
public final class JavadocExtractor {

  private final DocTrees trees;

  private JavadocExtractor(DocTrees trees) {
    this.trees = trees;
  }

  /**
   * 获取 Tree API 支持；当前编译器不提供时返回不抽取任何注释的实例。
   */
  public static JavadocExtractor create(ProcessingEnvironment processingEnv) {
    try {
      return new JavadocExtractor(DocTrees.instance(processingEnv));
    } catch (RuntimeException | LinkageError e) {
      return new JavadocExtractor(null);
    }
  }

  /**
   * 抽取元素（Controller 接口 / 方法 / 字段 / 枚举常量）的 Javadoc 描述；无注释时返回空字符串。
   */
  public String extract(Element element) {
    if (element == null || trees == null) {
      return "";
    }
    try {
      TreePath path = trees.getPath(element);
      if (path == null) {
        return "";
      }
      String raw = trees.getDocComment(path);
      return raw == null ? "" : clean(raw);
    } catch (RuntimeException e) {
      // 元素来自类文件、或当前编译对象没有对应的语法树时无注释可取
      return "";
    }
  }

  /**
   * 清洗注释：去行首标记、跳过块标签行、把内联标签与 HTML 标记转为纯文本，合并为单行。
   */
  static String clean(String raw) {
    StringBuilder body = new StringBuilder();
    boolean inBlockTag = false;
    for (String line : raw.split("\n", -1)) {
      String trimmed = stripLeadingStar(line);
      if (trimmed.isEmpty()) {
        continue;
      }
      if (isBlockTag(trimmed)) {
        // 块标签之后的缩进续行属于该标签，不再进入正文
        inBlockTag = true;
        continue;
      }
      if (inBlockTag) {
        continue;
      }
      if (body.length() > 0) {
        body.append(' ');
      }
      body.append(trimmed);
    }
    // 内联标签可能跨行书写，合并为一行后再统一转换
    return toPlainText(body.toString());
  }

  /**
   * 抽取 {@code @param} 块标签：参数名 → 描述；无注释或当前编译器不提供语法树时返回空映射。
   */
  public Map<String, String> extractParameters(Element element) {
    if (element == null || trees == null) {
      return Map.of();
    }
    try {
      TreePath path = trees.getPath(element);
      if (path == null) {
        return Map.of();
      }
      String raw = trees.getDocComment(path);
      return raw == null ? Map.of() : parseParameters(raw);
    } catch (RuntimeException e) {
      return Map.of();
    }
  }

  /**
   * 解析 {@code @param} 块标签。
   * <p>
   * 兼容 {@code @param name 描述} 与 {@code @param name} 换行书写描述两种形式；参数描述可跨多行，合并为单行。
   */
  static Map<String, String> parseParameters(String raw) {
    Map<String, String> parameters = new LinkedHashMap<>();
    String currentName = null;
    StringBuilder currentDoc = null;

    for (String line : raw.split("\n", -1)) {
      String trimmed = stripLeadingStar(line);
      if (trimmed.isEmpty()) {
        continue;
      }
      if (trimmed.startsWith("@") && !trimmed.startsWith("{@")) {
        if (currentName != null) {
          parameters.put(currentName, toPlainText(currentDoc == null ? "" : currentDoc.toString()));
        }
        currentName = null;
        currentDoc = null;
        if (!trimmed.startsWith("@param")) {
          continue;
        }
        String rest = trimmed.substring("@param".length()).trim();
        int split = indexOfWhiteSpace(rest);
        if (split < 0) {
          currentName = rest;
        } else {
          currentName = rest.substring(0, split);
          currentDoc = new StringBuilder(rest.substring(split).trim());
        }
        continue;
      }
      if (currentName != null) {
        if (currentDoc == null) {
          currentDoc = new StringBuilder();
        }
        if (!currentDoc.isEmpty()) {
          currentDoc.append(' ');
        }
        currentDoc.append(trimmed);
      }
    }
    if (currentName != null) {
      parameters.put(currentName, toPlainText(currentDoc == null ? "" : currentDoc.toString()));
    }
    return parameters;
  }

  private static int indexOfWhiteSpace(String text) {
    for (int i = 0; i < text.length(); i++) {
      if (Character.isWhitespace(text.charAt(i))) {
        return i;
      }
    }
    return -1;
  }

  private static String stripLeadingStar(String line) {
    String trimmed = line.trim();
    return trimmed.startsWith("*") ? trimmed.substring(1).trim() : trimmed;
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
