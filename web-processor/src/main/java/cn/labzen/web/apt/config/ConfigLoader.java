package cn.labzen.web.apt.config;

import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.RoundEnvironment;
import javax.tools.Diagnostic;
import javax.tools.FileObject;
import javax.tools.StandardLocation;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.Properties;

import static cn.labzen.web.apt.definition.ProcessorOptions.CONFIG_DIR;

/**
 * APT 处理器配置加载器
 * <p>
 * 从 {@code labzen.web.config} 读取配置：模块级配置优先，项目根配置仅补充未设置的项。
 * 配置目录由 {@code -Alabzen.web.config=<dir>} 指定；未指定时从当前工作目录向上查找 pom.xml 定位。
 * 加载过程只做文件系统读取，不访问 Filer、Elements 或 Types，可在首个处理轮次安全执行。
 */
public final class ConfigLoader {

  private static final String CONFIG_FILE_NAME = "labzen.web.config";

  /**
   * 探测编译输出目录时使用的相对名；Filer 不接受包名与相对名同时为空
   */
  private static final String PROBE_FILE_NAME = "labzen-probe";

  private ConfigLoader() {
  }

  /**
   * 加载配置文件
   *
   * @param processingEnv 注解处理环境，用于读取 -A 参数与输出诊断
   * @return 配置对象，读取失败时返回仅含默认值的配置
   */
  public static Config load(ProcessingEnvironment processingEnv) {
    return load(processingEnv, null);
  }

  /**
   * 加载配置文件（带编译轮次上下文）。
   *
   * @param processingEnv 注解处理环境，用于读取 -A 参数与输出诊断
   * @param roundEnv      当前处理轮次；提供时据此定位真实输出目录，避免依赖 javac 进程工作目录，兼容 IDE 编译
   * @return 配置对象，读取失败时返回仅含默认值的配置
   */
  public static Config load(ProcessingEnvironment processingEnv, RoundEnvironment roundEnv) {
    var merged = new Properties();

    var moduleDir = findModuleRootDir(processingEnv, roundEnv);
    loadInto(merged, new File(moduleDir, CONFIG_FILE_NAME), processingEnv);

    var rootDir = findMavenRootDir(moduleDir);
    if (!rootDir.equals(moduleDir)) {
      var rootProps = new Properties();
      if (loadInto(rootProps, new File(rootDir, CONFIG_FILE_NAME), processingEnv)) {
        rootProps.forEach((key, value) -> merged.putIfAbsent(key, value));
      }
    }

    return new Config(merged);
  }

  private static boolean loadInto(Properties target, File configFile, ProcessingEnvironment processingEnv) {
    if (!configFile.isFile()) {
      return false;
    }
    try (InputStream is = configFile.toURI().toURL().openStream()) {
      target.load(is);
      return true;
    } catch (IOException e) {
      processingEnv.getMessager().printMessage(Diagnostic.Kind.WARNING,
          "Labzen web processor: 无法读取配置 " + configFile.getAbsolutePath() + "：" + e.getMessage());
      return false;
    }
  }

  /**
   * 定位模块根目录。
   * <p>
   * 优先使用 -A 参数指定的目录；否则借助编译输出目录反推（不依赖 javac 进程工作目录，兼容 IDE 编译）；
   * 仍失败时回退到工作目录策略。
   *
   * @param processingEnv 注解处理环境
   * @param roundEnv      当前处理轮次，提供时启用输出目录反推
   */
  private static File findModuleRootDir(ProcessingEnvironment processingEnv, RoundEnvironment roundEnv) {
    String configured = processingEnv.getOptions().get(CONFIG_DIR);
    if (configured != null && !configured.isBlank()) {
      File dir = new File(configured).getAbsoluteFile();
      if (dir.isDirectory()) {
        return dir;
      }
      File parent = dir.getParentFile();
      return parent != null ? parent : fallbackWorkingDir(processingEnv);
    }

    if (roundEnv != null) {
      File fromOutput = findModuleRootDirFromOutput(processingEnv);
      if (fromOutput != null) {
        return fromOutput;
      }
    }
    return fallbackWorkingDir(processingEnv);
  }

  private static File fallbackWorkingDir(ProcessingEnvironment processingEnv) {
    File workingDir = new File(System.getProperty("user.dir", ".")).getAbsoluteFile();
    File current = workingDir;
    while (current != null) {
      if (new File(current, "pom.xml").isFile()) {
        return current;
      }
      current = current.getParentFile();
    }
    return workingDir;
  }

  /**
   * 通过编译输出目录反推模块根目录。
   * <p>
   * 编译输出目录（如 Maven 的 target/classes 或 IDE 的 out/production/classes）必然位于模块内，
   * 其向上遇到的第一个含 pom.xml 的目录即为模块根。该策略不依赖 javac 进程的工作目录，
   * 因此在 IDE 内编译时也能正确定位 labzen.web.config。
   *
   * @param processingEnv 注解处理环境
   * @return 模块根目录，无法探测时返回 null
   */
  private static File findModuleRootDirFromOutput(ProcessingEnvironment processingEnv) {
    try {
      // 包名与相对名同时为空时 Filer 会拒绝该请求，探测名必须非空
      FileObject output = processingEnv.getFiler().getResource(StandardLocation.CLASS_OUTPUT, "", PROBE_FILE_NAME);
      if (output == null) {
        return null;
      }
      URI uri = output.toUri();
      if (uri != null && uri.isAbsolute()) {
        File dir = new File(uri);
        while (dir != null) {
          if (new File(dir, "pom.xml").isFile()) {
            return dir;
          }
          dir = dir.getParentFile();
        }
      }
    } catch (IOException | RuntimeException e) {
      // 个别环境下 CLASS_OUTPUT 不可探测，交由工作目录策略兜底
    }
    return null;
  }

  /**
   * 查找 Maven 项目的根目录
   * <p>
   * 从指定目录向上遍历，找到最顶层的包含 pom.xml 的目录。
   *
   * @param fromDir 起始目录
   * @return Maven 根目录
   */
  private static File findMavenRootDir(File fromDir) {
    var current = fromDir;
    File lastPomDir = null;

    while (current != null) {
      var pomFile = new File(current, "pom.xml");
      if (pomFile.exists()) {
        lastPomDir = current;
      }
      current = current.getParentFile();
    }

    return (lastPomDir != null) ? lastPomDir : fromDir;
  }
}
