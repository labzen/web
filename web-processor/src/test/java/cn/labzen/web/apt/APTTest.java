package cn.labzen.web.apt;

import com.google.testing.compile.Compilation;
import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import javax.tools.Diagnostic;
import javax.tools.JavaFileObject;
import java.io.File;
import java.io.IOException;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static cn.labzen.web.apt.definition.JUnitConstants.JUNIT_OUTPUT_DIR;
import static com.google.testing.compile.Compiler.javac;

public class APTTest {

  @BeforeAll
  static void setup() throws IOException {
    System.setProperty(JUNIT_OUTPUT_DIR, "generated-test-sources");
  }

  @AfterAll
  static void teardown() throws IOException {
    System.clearProperty(JUNIT_OUTPUT_DIR);
  }

  @Test
  public void test() throws IOException {
    // 创建 JavaFileObject
    JavaFileObject fileObject = readTextFile("MenuController.txt", "cn.labzen.web.apt.MenuController");

    // 执行编译 + 注解处理器
    Compilation compilation = javac()
      .withProcessors(new LabzenWebProcessor())
      .compile(fileObject);

    // 打印编译日志
    List<Diagnostic<? extends JavaFileObject>> messages = compilation.diagnostics();
    for (Diagnostic<? extends JavaFileObject> msg : messages) {
      System.out.println(msg);
    }

    // 断言编译成功
    Assertions.assertEquals(Compilation.Status.SUCCESS, compilation.status());

    // 验证元数据文件已生成
    boolean metaFound = compilation.generatedFiles().stream()
      .anyMatch(f -> f.getName().endsWith(".meta.json"));
    Assertions.assertTrue(metaFound, "应生成 META-INF/labzen/MenuController.meta.json 元数据文件");

    // 验证默认（FORM）模式下生成的实现类落型
    Path implPath = Paths.get("target",
        "generated-test-sources",
        "cn",
        "labzen",
        "web",
        "apt",
        "MenuControllerImpl.java");
    Assertions.assertTrue(Files.exists(implPath), "应生成 MenuControllerImpl.java");
    String impl = Files.readString(implPath);
    Assertions.assertTrue(impl.contains("@ModelAttribute MenuDto resource"), "FORM 模式下资源入参应落为 @ModelAttribute");
    Assertions.assertFalse(impl.contains("@RequestBody"), "FORM 模式下不应生成 @RequestBody");
    Assertions.assertFalse(impl.contains("== null ?"), "默认不应生成空请求体兜底表达式");

    // T2.6 验证文档元数据类已生成且内嵌 JSON 常量（由 DocumentProcessor 经 Filer 生成）
    Optional<JavaFileObject> docMeta = compilation.generatedFiles().stream()
      .filter(f -> f.getName().endsWith("MenuControllerDoc.java"))
      .findFirst();
    Assertions.assertTrue(docMeta.isPresent(), "应生成 MenuControllerDoc 文档元数据类");
    String metaSrc = docMeta.get().getCharContent(true).toString();
    Assertions.assertTrue(metaSrc.contains("implements ApiDocMetadata"), "文档元数据类应实现 ApiDocMetadata");
    Assertions.assertTrue(metaSrc.contains("SCHEMA_VERSION = 1"), "文档元数据类应声明 SCHEMA_VERSION = 1");
    Assertions.assertTrue(metaSrc.contains("JSON ="), "文档元数据类应内嵌 JSON 常量");
    Assertions.assertTrue(metaSrc.contains("这里定义了一个快速入口"),
        "文档 JSON 应抽取方法 Javadoc（中文描述）");

    // T2.9 验证标准接口文档目录生效：继承自 StandardController / FileController 且未显式注释的方法
    // （create / remove 在定义接口中 override 但无 Javadoc；edit / removes / info / find / exports / imports /
    // importTemplate 仅继承）应使用目录中的专业文档，而非空描述。
    Assertions.assertTrue(metaSrc.contains("创建资源"),
        "标准方法 create（override 无注释）应使用目录中文档");
    Assertions.assertTrue(metaSrc.contains("分页查询资源列表"),
        "标准方法 find（仅继承）应使用目录中文档");
    Assertions.assertTrue(metaSrc.contains("下载导入模板"),
        "标准方法 importTemplate（仅继承）应使用目录中文档");
    // 标准方法应补齐 httpMethod（此前继承方法 httpMethod 为空）
    Assertions.assertTrue(metaSrc.contains("POST"), "标准方法应补齐 POST");
    Assertions.assertTrue(metaSrc.contains("GET"), "标准方法应补齐 GET");
    Assertions.assertTrue(metaSrc.contains("DELETE"), "标准方法应补齐 DELETE");

    // T2.6 验证生成的 Impl 已注入 @LabzenApiDoc 元数据类引用
    Assertions.assertTrue(impl.contains("@LabzenApiDoc(MenuControllerDoc.class)"),
        "生成的 Impl 应注入 @LabzenApiDoc 元数据类引用");

    // C1（零 therapi 依赖）：生成的 Impl 与文档元数据不应引用 therapi（框架仅用标准 javac DocTrees）
    Assertions.assertFalse(impl.toLowerCase().contains("therapi"),
        "C1: 生成的 Impl 不应依赖 therapi");
    Assertions.assertFalse(metaSrc.toLowerCase().contains("therapi"),
        "C1: 文档元数据不应依赖 therapi");

    // C2（schema 生成）：文档元数据应包含 schemas 段，并为引用的 DTO（如 MenuDto）生成 schema。
    // 注：字段级 Javadoc 抽取要求 DTO 与 Controller 同源编译（真实构建满足）；本隔离测试里 MenuDto 为预编译
    // 二进制类，源码 Javadoc 不可读，故仅断言 schema 段与 DTO schema 产物。字段描述合并语义由 web-doc 的
    // WebDocMergerTest 覆盖。
    Assertions.assertTrue(metaSrc.contains("schemas"),
        "C2: 文档元数据应包含 schemas 段");
    Assertions.assertTrue(metaSrc.contains("MenuDto"),
        "C2: 应为引用的 DTO（MenuDto）生成 schema");

    // C5（增量编译）：编译成功且无 FilerException；同一 Controller 内 methodName 不重复
    Optional<JavaFileObject> metaFile = compilation.generatedFiles().stream()
        .filter(f -> f.getName().endsWith(".meta.json"))
        .findFirst();
    Assertions.assertTrue(metaFile.isPresent(), "应生成 .meta.json 元数据文件");
    String metaJson = metaFile.get().getCharContent(true).toString();

    boolean filerError = compilation.diagnostics().stream()
        .anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR
            && d.getMessage(Locale.ROOT).contains("FilerException"));
    Assertions.assertFalse(filerError, "C5: 编译不应抛出 FilerException");

    Set<String> opNames = new HashSet<>();
    Matcher nameMatcher = Pattern.compile("\"methodName\"\\s*:\\s*\"([^\"]+)\"").matcher(metaJson);
    while (nameMatcher.find()) {
      opNames.add(nameMatcher.group(1));
    }
    int opCount = 0;
    Matcher countMatcher = Pattern.compile("\"methodName\"\\s*:\\s*\"").matcher(metaJson);
    while (countMatcher.find()) {
      opCount++;
    }
    Assertions.assertTrue(opNames.contains("create"), "元数据应包含 create 操作");
    Assertions.assertTrue(opNames.contains("find"), "元数据应包含 find 操作");
    Assertions.assertEquals(opCount, opNames.size(),
        "C5: 同一 Controller 内不应出现重复的 methodName（operationId）");

    // 打印生成的元数据文件内容
    compilation.generatedFiles().stream()
      .filter(f -> f.getName().endsWith(".meta.json"))
      .forEach(f -> {
        try {
          System.out.println("--- Generated: " + f.getName() + " ---");
          System.out.println(f.getCharContent(true));
        } catch (IOException e) {
          System.out.println("无法读取生成文件: " + e.getMessage());
        }
      });
  }

  private JavaFileObject readTextFile(String resourceName, String qualifiedName) throws IOException {
    URL resource = this.getClass().getClassLoader().getResource(resourceName);
    Assertions.assertNotNull(resource, "测试资源 " + resourceName + " 应存在");
    String sourceCode = Files.readString(new File(resource.getPath()).toPath());

    // 创建 JavaFileObject
    return JavaFileObjects.forSourceString(qualifiedName, sourceCode);
  }

  /**
   * C6：删除全部 Javadoc（方法 / 字段 / @param / @return）仍能生成合法文档，且文档阶段异常不影响
   * Impl 生成、编译不失败。
   */
  @Test
  public void testNoJavadocStillGenerates() throws IOException {
    JavaFileObject fileObject = readTextFile("NoJavadocController.txt", "cn.labzen.web.apt.NoJavadocController");

    Compilation compilation = javac()
        .withProcessors(new LabzenWebProcessor())
        .compile(fileObject);

    Assertions.assertEquals(Compilation.Status.SUCCESS, compilation.status(),
        "C6: 删除全部 Javadoc 仍应编译成功");

    Optional<JavaFileObject> docMeta = compilation.generatedFiles().stream()
        .filter(f -> f.getName().endsWith("NoJavadocControllerDoc.java"))
        .findFirst();
    Assertions.assertTrue(docMeta.isPresent(), "C6: 无 Javadoc 仍应生成文档元数据类");

    Path implPath = Paths.get("target",
        "generated-test-sources",
        "cn",
        "labzen",
        "web",
        "apt",
        "NoJavadocControllerImpl.java");
    Assertions.assertTrue(Files.exists(implPath), "C6: 无 Javadoc 仍应生成 Impl");
    String impl = Files.readString(implPath);
    Assertions.assertTrue(impl.contains("@LabzenApiDoc(NoJavadocControllerDoc.class)"),
        "C6: 生成的 Impl 仍应注入 @LabzenApiDoc");
  }

  /**
   * T3.3：枚举取值与字段校验约束抽取。需将 Controller、DTO、枚举、约束注解同源编译，使 APT 能读取源码
   * Javadoc 与注解；生成的文档 JSON 应携带 enumValues 与 constraints。
   */
  @Test
  public void testEnumAndValidationExtraction() throws IOException {
    JavaFileObject[] sources = readTextFiles(
        "cn/labzen/web/apt/service/ValidationAnnotations.txt",
        "cn/labzen/web/apt/service/StatusEnum.txt",
        "cn/labzen/web/apt/service/PayloadWithConstraints.txt",
        "cn/labzen/web/apt/service/EnumValidationController.txt");

    Compilation compilation = javac()
        .withProcessors(new LabzenWebProcessor())
        .compile(sources);

    Assertions.assertEquals(Compilation.Status.SUCCESS, compilation.status(),
        "枚举/约束 fixture 应编译成功");

    Optional<JavaFileObject> docMeta = compilation.generatedFiles().stream()
        .filter(f -> f.getName().endsWith("EnumValidationControllerDoc.java"))
        .findFirst();
    Assertions.assertTrue(docMeta.isPresent(), "应生成 EnumValidationControllerDoc");
    String metaSrc = docMeta.get().getCharContent(true).toString();

    // 字段约束抽取（泛型读取 Bean Validation 注解，不依赖具体校验框架）。
    // 注：JSON 作为 Java 字符串常量内嵌，引号被转义为 \"，故断言使用转义形式。
    Assertions.assertTrue(metaSrc.contains("\\\"required\\\":true"),
        "name 的 @NotBlank 应抽取为 required=true");
    Assertions.assertTrue(metaSrc.contains("\\\"minLength\\\":2"),
        "name 的 @Size(min=2) 应抽取为 minLength=2");
    Assertions.assertTrue(metaSrc.contains("\\\"maxLength\\\":20"),
        "name 的 @Size(max=20) 应抽取为 maxLength=20");
    Assertions.assertTrue(metaSrc.contains("\\\"minimum\\\":0.0"),
        "age 的 @Min(0) 应抽取为 minimum=0");
    Assertions.assertTrue(metaSrc.contains("\\\"maximum\\\":150.0"),
        "age 的 @Max(150) 应抽取为 maximum=150");
    Assertions.assertTrue(metaSrc.contains("\\\"pattern\\\":\\\"^[A-Z]{3}$\\\""),
        "code 的 @Pattern 应抽取为 pattern");

    // 枚举取值抽取
    Assertions.assertTrue(metaSrc.contains("\\\"enumValues\\\":["),
        "StatusEnum 应生成 enumValues");
    Assertions.assertTrue(metaSrc.contains("\\\"value\\\":\\\"ENABLED\\\""),
        "枚举常量 ENABLED 应抽取");
    Assertions.assertTrue(metaSrc.contains("启用"),
        "枚举常量 ENABLED 的 Javadoc 应抽取");
    Assertions.assertTrue(metaSrc.contains("\\\"value\\\":\\\"DISABLED\\\""),
        "枚举常量 DISABLED 应抽取");
  }

  private JavaFileObject[] readTextFiles(String... resources) throws IOException {
    JavaFileObject[] arr = new JavaFileObject[resources.length];
    for (int i = 0; i < resources.length; i++) {
      String qn = resources[i].replace(".txt", "").replace('/', '.');
      arr[i] = readTextFile(resources[i], qn);
    }
    return arr;
  }
}
