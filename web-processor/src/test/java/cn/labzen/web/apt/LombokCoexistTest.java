package cn.labzen.web.apt;

import com.google.testing.compile.JavaFileObjects;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import javax.annotation.processing.Processor;
import javax.lang.model.SourceVersion;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.ServiceLoader;

import static cn.labzen.web.apt.definition.JUnitConstants.JUNIT_OUTPUT_DIR;
import static cn.labzen.web.apt.definition.ProcessorOptions.CONFIG_DIR;
import static cn.labzen.web.apt.definition.ProcessorOptions.DUMP_SOURCE;
import static cn.labzen.web.apt.definition.TypeNames.APT_ANNOTATION_LABZEN_REST_CONTROLLER;

/**
 * Lombok 与注解处理器共存的编译门禁。
 * <p>
 * 覆盖三类契约：标准 SPI 只注册本处理器、处理器不声明已处理任何注解、Lombok 修改 AST 的处理器
 * 排在前面时业务类的父类与 Lombok 生成成员在字节码中完整保留。
 */
class LombokCoexistTest {

  private static final String SPI_RESOURCE = "META-INF/services/javax.annotation.processing.Processor";

  private String previousOutputDir;
  private Path output;

  @BeforeEach
  void setUp() throws Exception {
    previousOutputDir = System.getProperty(JUNIT_OUTPUT_DIR);
    System.clearProperty(JUNIT_OUTPUT_DIR);
    output = Files.createTempDirectory("labzen-lombok-coexist-");
  }

  @AfterEach
  void tearDown() {
    if (previousOutputDir != null) {
      System.setProperty(JUNIT_OUTPUT_DIR, previousOutputDir);
    }
  }

  @Test
  void standardSpiRegistersOnlyLabzenWebProcessor() throws Exception {
    URL resource = getClass().getClassLoader().getResource(SPI_RESOURCE);
    Assertions.assertNotNull(resource, "标准 SPI 文件应存在于 classpath");

    List<String> providers;
    try (InputStream is = resource.openStream();
         BufferedReader reader = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
      providers = reader.lines()
                        .map(String::trim)
                        .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                        .toList();
    }

    Assertions.assertEquals(List.of(LabzenWebProcessor.class.getName()), providers,
        "业务方 processor path 上只应多出 LabzenWebProcessor 一个处理器");
  }

  @Test
  void processorDeclaresSingleAnnotationAndOptions() {
    LabzenWebProcessor processor = new LabzenWebProcessor();

    Assertions.assertEquals(java.util.Set.of(APT_ANNOTATION_LABZEN_REST_CONTROLLER),
        processor.getSupportedAnnotationTypes(), "注解声明应只覆盖 @LabzenRestController");
    Assertions.assertTrue(processor.getSupportedSourceVersion().compareTo(SourceVersion.RELEASE_21) >= 0);
    Assertions.assertTrue(processor.getSupportedOptions().containsAll(java.util.Set.of(CONFIG_DIR, DUMP_SOURCE)));
  }

  @Test
  void lombokMembersAndSuperclassSurviveWithExplicitProcessorOrder() throws Exception {
    List<Processor> processors = lombokProcessors();
    Assertions.assertFalse(processors.isEmpty(), "Lombok 注解处理器应位于测试 classpath");
    processors.add(new LabzenWebProcessor());

    String diagnostics = compile(processors);
    Assertions.assertTrue(diagnostics.isEmpty(), () -> "共存编译不应产生 ERROR，实际诊断：" + diagnostics);

    try (URLClassLoader loader = new URLClassLoader(new URL[]{output.toUri().toURL()},
        getClass().getClassLoader())) {
      Class<?> dto = loader.loadClass("probe.LombokDto");
      Class<?> base = loader.loadClass("probe.BaseDto");

      Assertions.assertEquals(base, dto.getSuperclass(), "super_class 应指向 BaseDto");
      Assertions.assertNotNull(dto.getMethod("getName"), "Lombok 应生成 getName()");
      Assertions.assertNotNull(dto.getMethod("setName", String.class), "Lombok 应生成 setName(String)");
    }
  }

  /**
   * 以显式处理器顺序编译，返回 ERROR 级别诊断文本
   */
  private String compile(List<Processor> processors) throws Exception {
    JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
    Assertions.assertNotNull(compiler, "测试需运行在 JDK 上");

    DiagnosticCollector<JavaFileObject> collector = new DiagnosticCollector<>();
    try (StandardJavaFileManager fileManager =
             compiler.getStandardFileManager(collector, Locale.ROOT, StandardCharsets.UTF_8)) {
      fileManager.setLocation(StandardLocation.CLASS_OUTPUT, List.of(output.toFile()));
      fileManager.setLocation(StandardLocation.CLASS_PATH, classPath());

      List<JavaFileObject> units = List.of(
          JavaFileObjects.forSourceString("probe.BaseDto",
              "package probe; public class BaseDto {}"),
          JavaFileObjects.forSourceString("probe.LombokDto", """
              package probe;
              import lombok.Getter;
              import lombok.Setter;
              @Getter @Setter
              public class LombokDto extends BaseDto { private String name; }
              """),
          JavaFileObjects.forSourceString("cn.labzen.web.apt.MenuController", controllerSource()));

      JavaCompiler.CompilationTask task = compiler.getTask(null, fileManager, collector,
          List.of("-encoding", "UTF-8", "-parameters"), null, units);
      task.setProcessors(processors);
      Assertions.assertTrue(task.call(), () -> "编译应成功，诊断：" + collector.getDiagnostics());

      return collector.getDiagnostics().stream()
                      .filter(d -> d.getKind() == javax.tools.Diagnostic.Kind.ERROR)
                      .map(Object::toString)
                      .reduce("", (a, b) -> a + System.lineSeparator() + b);
    }
  }

  /**
   * 按 SPI 顺序取 Lombok 处理器，保证其排在 LabzenWebProcessor 之前
   */
  private static List<Processor> lombokProcessors() {
    List<Processor> processors = new ArrayList<>();
    ServiceLoader.load(Processor.class, LombokCoexistTest.class.getClassLoader()).stream()
                 .map(ServiceLoader.Provider::get)
                 .filter(p -> p.getClass().getName().startsWith("lombok."))
                 .forEach(processors::add);
    return processors;
  }

  private static List<File> classPath() {
    return Arrays.stream(System.getProperty("java.class.path", "").split(File.pathSeparator))
                 .filter(entry -> !entry.isBlank())
                 .map(File::new)
                 .toList();
  }

  private static String controllerSource() throws Exception {
    URL resource = LombokCoexistTest.class.getClassLoader().getResource("MenuController.txt");
    Assertions.assertNotNull(resource, "测试资源 MenuController.txt 应存在");
    return Files.readString(Paths.get(resource.toURI()));
  }
}
