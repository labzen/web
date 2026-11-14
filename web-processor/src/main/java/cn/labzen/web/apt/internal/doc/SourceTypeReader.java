package cn.labzen.web.apt.internal.doc;

import com.sun.source.tree.AnnotationTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.DocTrees;
import com.sun.source.util.TreePath;
import com.sun.source.util.Trees;

import javax.annotation.processing.ProcessingEnvironment;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeMirror;
import java.util.ArrayList;
import java.util.List;

/**
 * 基于语法树的类型信息读取器。
 * <p>
 * 注解处理运行在编译轮次中，此时 javac 尚未完成对所有源类型的成员解析。通过 {@code Elements} 的成员 API
 * 读取同一次编译中的类型，会提前触发 {@code ClassSymbol} 的完成过程：一旦此刻其父类型不可解析，
 * 父类型会被固化为错误类型，最终生成的 class 文件里父类名就会丢失包名或退化为 {@code Object}。
 * <p>
 * 因此对"本次编译中拥有语法树"的类型，一律从语法树读取字段、类型与注释；只有来自 classpath、
 * 本就不参与本次写出的类型才使用 {@code Elements}。
 */
public final class SourceTypeReader {

  private static final String[] REQUIRED_ANNOTATIONS = {"NotNull", "NotBlank", "NotEmpty"};

  private final Trees trees;
  private final DocTrees docTrees;

  private SourceTypeReader(Trees trees, DocTrees docTrees) {
    this.trees = trees;
    this.docTrees = docTrees;
  }

  /**
   * 获取语法树支持；编译器不提供时返回不支持任何语法树读取的实例。
   */
  public static SourceTypeReader create(ProcessingEnvironment processingEnv) {
    try {
      return new SourceTypeReader(Trees.instance(processingEnv), DocTrees.instance(processingEnv));
    } catch (RuntimeException | LinkageError e) {
      return new SourceTypeReader(null, null);
    }
  }

  /**
   * 该类型在本次编译中是否有语法树
   */
  public boolean hasSource(TypeElement element) {
    return classTreeOf(element) != null;
  }

  /**
   * 取类型的语法树
   */
  public ClassTree classTreeOf(TypeElement element) {
    if (trees == null) {
      return null;
    }
    try {
      TreePath path = trees.getPath(element);
      return path == null || !(path.getLeaf() instanceof ClassTree classTree) ? null : classTree;
    } catch (RuntimeException e) {
      return null;
    }
  }

  /**
   * 取类型的实例字段（不含静态字段与枚举常量）
   */
  public List<VariableTree> fieldsOf(TypeElement element) {
    ClassTree classTree = classTreeOf(element);
    if (classTree == null) {
      return List.of();
    }
    List<VariableTree> fields = new ArrayList<>();
    for (Tree member : classTree.getMembers()) {
      if (member instanceof VariableTree variable
          && !variable.getModifiers().getFlags().contains(Modifier.STATIC)) {
        fields.add(variable);
      }
    }
    return fields;
  }

  /**
   * 读取字段声明处标注的类型
   */
  public TypeMirror typeOfField(TypeElement owner, VariableTree field) {
    TreePath path = pathOf(owner, field);
    if (path == null) {
      return null;
    }
    try {
      return trees.getTypeMirror(path);
    } catch (RuntimeException e) {
      return null;
    }
  }

  /**
   * 读取字段的源码注释
   */
  public String docOf(TypeElement owner, Tree member) {
    TreePath path = pathOf(owner, member);
    if (path == null || docTrees == null) {
      return "";
    }
    try {
      String raw = docTrees.getDocComment(path);
      return raw == null ? "" : JavadocExtractor.clean(raw);
    } catch (RuntimeException e) {
      return "";
    }
  }

  /**
   * 从字段声明上的注解读取校验约束（按注解简单名匹配，不依赖具体校验框架）
   */
  public FieldConstraints constraintsOf(VariableTree field) {
    Boolean required = null;
    Integer minLength = null;
    Integer maxLength = null;
    Double minimum = null;
    Double maximum = null;
    String pattern = null;

    for (AnnotationTree annotation : field.getModifiers().getAnnotations()) {
      String name = simpleNameOf(annotation.getAnnotationType().toString());
      if (isRequiredAnnotation(name)) {
        required = Boolean.TRUE;
        continue;
      }
      for (ExpressionTree argument : annotation.getArguments()) {
        if (!(argument instanceof AssignmentTree assignment)) {
          continue;
        }
        String attribute = assignment.getVariable().toString();
        String value = assignment.getExpression().toString();
        switch (name) {
          case "Size" -> {
            if ("min".equals(attribute)) {
              minLength = parseInt(value, minLength);
            }
            if ("max".equals(attribute)) {
              maxLength = parseInt(value, maxLength);
            }
          }
          case "Min" -> {
            if ("value".equals(attribute)) {
              minimum = parseDouble(value, minimum);
            }
          }
          case "Max" -> {
            if ("value".equals(attribute)) {
              maximum = parseDouble(value, maximum);
            }
          }
          case "Pattern" -> {
            if ("regexp".equals(attribute)) {
              pattern = unquote(value);
            }
          }
          default -> {
            // 其它注解忽略
          }
        }
      }
    }

    if (required == null && minLength == null && maxLength == null
        && minimum == null && maximum == null && pattern == null) {
      return null;
    }
    return new FieldConstraints(required, minLength, maxLength, minimum, maximum, pattern);
  }

  private TreePath pathOf(TypeElement owner, Tree member) {
    if (trees == null) {
      return null;
    }
    try {
      TreePath ownerPath = trees.getPath(owner);
      if (ownerPath == null) {
        return null;
      }
      return TreePath.getPath(ownerPath.getCompilationUnit(), member);
    } catch (RuntimeException e) {
      return null;
    }
  }

  private static boolean isRequiredAnnotation(String name) {
    for (String candidate : REQUIRED_ANNOTATIONS) {
      if (candidate.equals(name)) {
        return true;
      }
    }
    return false;
  }

  private static String simpleNameOf(String typeName) {
    int index = typeName.lastIndexOf('.');
    return index < 0 ? typeName : typeName.substring(index + 1);
  }

  private static Integer parseInt(String text, Integer fallback) {
    try {
      return Integer.valueOf(text.trim());
    } catch (NumberFormatException e) {
      return fallback;
    }
  }

  private static Double parseDouble(String text, Double fallback) {
    try {
      return Double.valueOf(text.trim());
    } catch (NumberFormatException e) {
      return fallback;
    }
  }

  private static String unquote(String text) {
    String trimmed = text.trim();
    if (trimmed.length() >= 2 && trimmed.charAt(0) == '"' && trimmed.charAt(trimmed.length() - 1) == '"') {
      return trimmed.substring(1, trimmed.length() - 1);
    }
    return trimmed;
  }
}
