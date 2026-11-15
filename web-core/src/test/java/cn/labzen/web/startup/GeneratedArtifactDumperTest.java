package cn.labzen.web.startup;

import cn.labzen.logger.kernel.LabzenLogger;
import cn.labzen.web.startup.fixture.DemoController;
import cn.labzen.web.startup.model.ControllerContract;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;

/**
 * 诊断产物导出测试。
 * <p>
 * 日志器以深度桩替身注入，避免依赖运行时的日志配置初始化。
 */
class GeneratedArtifactDumperTest {

  private static final Path ROOT = Path.of("target", "labzen-generated");

  private LabzenLogger logger;

  @BeforeEach
  void setUp() {
    logger = mock(LabzenLogger.class, RETURNS_DEEP_STUBS);
  }

  @Test
  void writesClassBytesWhenEnabled() throws IOException {
    byte[] bytes = {(byte) 0xCA, (byte) 0xFE, (byte) 0xBA, (byte) 0xBE};
    String className = "cn.labzen.web.startup.fixture.DumpProbe" + System.nanoTime();
    Path target = ROOT.resolve(className + ".class");

    try {
      GeneratedArtifactDumper.of(true, logger).dumpClass(className, bytes);

      Assertions.assertTrue(Files.exists(target), "开启导出时应写出 class 文件");
      Assertions.assertArrayEquals(bytes, Files.readAllBytes(target));
    } finally {
      Files.deleteIfExists(target);
    }
  }

  @Test
  void writesNothingWhenDisabled() {
    String className = "cn.labzen.web.startup.fixture.DumpProbeDisabled" + System.nanoTime();

    GeneratedArtifactDumper.of(false, logger).dumpClass(className, new byte[]{1});

    Assertions.assertFalse(Files.exists(ROOT.resolve(className + ".class")));
  }

  @Test
  void writesContractJson() throws IOException {
    ControllerContract contract = ControllerContractResolver.resolve(DemoController.class, "");
    Path target = ROOT.resolve(contract.beanName() + ".json");

    try {
      GeneratedArtifactDumper.of(true, logger).dumpContract(contract);

      Assertions.assertTrue(Files.exists(target), "开启导出时应写出契约 JSON");
      String json = Files.readString(target);
      Assertions.assertTrue(json.contains(DemoController.class.getName()));
      Assertions.assertTrue(json.contains("\"endpoints\""));
    } finally {
      Files.deleteIfExists(target);
    }
  }
}
