package cn.labzen.web.apt.config;

import javax.annotation.processing.ProcessingEnvironment;
import javax.tools.Diagnostic;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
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

  private ConfigLoader() {
  }

  /**
   * 加载配置文件
   *
   * @param processingEnv 注解处理环境，用于读取 -A 参数与输出诊断
   * @return 配置对象，读取失败时返回仅含默认值的配置
   */
  public static Config load(ProcessingEnvironment processingEnv) {
    var merged = new Properties();

    var moduleDir = findModuleRootDir(processingEnv);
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
   * 定位模块根目录
   * <p>
   * 优先使用 -A 参数指定的目录；否则从当前工作目录向上查找最近的含 pom.xml 的目录，
   * 找不到时回退到当前工作目录。
   */
  private static File findModuleRootDir(ProcessingEnvironment processingEnv) {
    String configured = processingEnv.getOptions().get(CONFIG_DIR);
    if (configured != null && !configured.isBlank()) {
      File dir = new File(configured).getAbsoluteFile();
      if (dir.isDirectory()) {
        return dir;
      }
      File parent = dir.getParentFile();
      return parent != null ? parent : new File(System.getProperty("user.dir", ".")).getAbsoluteFile();
    }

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
