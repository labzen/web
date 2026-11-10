package cn.labzen.web.apt;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import javax.tools.JavaFileObject;
import java.io.File;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.List;

import static com.google.testing.compile.Compiler.javac;

/**
 * T0.1 门禁验证：在 javac（compile-testing）环境下确认 {@link DocTrees} 可抽取中文 Javadoc 正文与块标签。
 */
public class JavadocProbeTest {

  @Test
  public void docTreesExtractsChineseJavadocAndBlockTags() throws Exception {
    URL resource = getClass().getClassLoader().getResource("JavadocSample.txt");
    Assertions.assertNotNull(resource);
    String sourceCode = Files.readString(new File(resource.getPath()).toPath());

    JavaFileObject fileObject = JavaFileObjects.forSourceString(
        "cn.labzen.web.apt.JavadocSample", sourceCode);

    Compilation compilation = javac()
      .withProcessors(new JavadocProbeProcessor())
      .compile(fileObject);

    Assertions.assertEquals(Compilation.Status.SUCCESS, compilation.status(), "探针编译应成功");

    List<JavaFileObject> probes = compilation.generatedFiles()
      .stream()
      .filter(f -> f.getName().endsWith("javadoc-probe.txt"))
      .toList();
    Assertions.assertFalse(probes.isEmpty(), "应生成 javadoc-probe.txt");

    StringBuilder all = new StringBuilder();
    for (JavaFileObject probe : probes) {
      all.append(probe.getCharContent(true));
    }
    String result = all.toString();
    System.out.println("--- JavadocProbe 输出 ---\n" + result);

    // 中文正文
    Assertions.assertTrue(result.contains("创建菜单项"), "应抽取到中文 Javadoc 正文");
    // @param 块标签
    Assertions.assertTrue(result.contains("PARAM:"), "应抽取到 @param 块标签");
    Assertions.assertTrue(result.contains("菜单名称"), "应抽取到 @param 的中文描述");
    // @return 块标签
    Assertions.assertTrue(result.contains("RETURN:"), "应抽取到 @return 块标签");
    // @see 块标签
    Assertions.assertTrue(result.contains("SEE:java.lang.String"), "应抽取到 @see 块标签");
  }
}
