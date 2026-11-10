package cn.labzen.web.apt;

import com.sun.source.util.DocTrees;
import com.sun.source.util.TreePath;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.annotation.processing.SupportedSourceVersion;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.tools.Diagnostic;
import javax.tools.FileObject;
import javax.tools.StandardLocation;

import java.io.IOException;
import java.io.Writer;
import java.util.Set;

/**
 * T0.1 门禁探针：验证在 APT（javac）环境下，能否通过 {@link DocTrees} 抽取中文 Javadoc 正文与
 * {@code @param} / {@code @return} / {@code @see} 等块标签。产物为 {@code javadoc-probe.txt} 资源文件，
 * 供 {@code JavadocProbeTest} 断言。仅用于门禁验证，不属于正式实现代码。
 */
@SupportedAnnotationTypes("*")
@SupportedSourceVersion(SourceVersion.RELEASE_21)
public class JavadocProbeProcessor extends AbstractProcessor {

  @Override
  public synchronized void init(ProcessingEnvironment processingEnv) {
    super.init(processingEnv);
  }

  @Override
  public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
    if (roundEnv.processingOver()) {
      return false;
    }

    DocTrees trees = DocTrees.instance(processingEnv);

    for (Element root : roundEnv.getRootElements()) {
      if (root.getKind() != ElementKind.INTERFACE) {
        continue;
      }
      if (!"JavadocSample".equals(root.getSimpleName().toString())) {
        continue;
      }

      StringBuilder sb = new StringBuilder();
      for (Element enclosed : root.getEnclosedElements()) {
        if (enclosed.getKind() != ElementKind.METHOD) {
          continue;
        }

        String raw = extractDocComment(trees, enclosed);
        sb.append("METHOD=").append(enclosed.getSimpleName()).append('\n');
        String safe = raw == null ? "null" : raw.replace("\n", "\\n").replace("\r", "");
        sb.append("RAW<<").append(safe).append(">>\n");

        if (raw != null) {
          for (String line : raw.split("\n")) {
            String trimmed = line.trim();
            if (trimmed.startsWith("@param ")) {
              sb.append("PARAM:").append(trimmed.substring("@param ".length()).trim()).append('\n');
            } else if (trimmed.startsWith("@return ")) {
              sb.append("RETURN:").append(trimmed.substring("@return ".length()).trim()).append('\n');
            } else if (trimmed.startsWith("@see ")) {
              sb.append("SEE:").append(trimmed.substring("@see ".length()).trim()).append('\n');
            }
          }
        }
      }

      writeResource(sb.toString());
    }
    return false;
  }

  private String extractDocComment(DocTrees trees, Element element) {
    TreePath path = trees.getPath(element);
    if (path == null) {
      return null;
    }
    return trees.getDocComment(path);
  }

  private void writeResource(String content) {
    try {
      FileObject fo = processingEnv.getFiler()
                                    .createResource(StandardLocation.CLASS_OUTPUT, "", "javadoc-probe.txt");
      try (Writer writer = fo.openWriter()) {
        writer.write(content);
      }
    } catch (IOException e) {
      processingEnv.getMessager()
                    .printMessage(Diagnostic.Kind.ERROR, "JavadocProbe 写入资源失败: " + e.getMessage());
    }
  }
}
