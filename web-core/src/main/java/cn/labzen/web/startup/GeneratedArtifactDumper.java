package cn.labzen.web.startup;

import cn.labzen.logger.Loggers;
import cn.labzen.logger.kernel.LabzenLogger;
import cn.labzen.logger.kernel.enums.Status;
import cn.labzen.web.startup.model.ControllerContract;
import cn.labzen.web.startup.model.EndpointModel;
import com.fasterxml.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static cn.labzen.web.api.definition.Constants.LOGGER_SCENE_WEB_INIT;

/**
 * 实现物诊断产物导出器。
 * <p>
 * 仅在排查时开启：{@code PROXY} 导出接口契约 JSON，{@code SUBCLASS} 导出生成的 class 文件，
 * 统一落在 {@code target/labzen-generated} 下。产物只写不读，绝不作为启动加载源。
 * 导出失败不影响启动。
 */
public final class GeneratedArtifactDumper {

  private static final LabzenLogger LOGGER = Loggers.getLogger(GeneratedArtifactDumper.class);

  private static final Path ROOT = Path.of("target", "labzen-generated");

  private static final ObjectMapper MAPPER = new ObjectMapper();

  private static final GeneratedArtifactDumper DISABLED = new GeneratedArtifactDumper(false, LOGGER);

  private final boolean enabled;

  private final LabzenLogger logger;

  private GeneratedArtifactDumper(boolean enabled, LabzenLogger logger) {
    this.enabled = enabled;
    this.logger = logger;
  }

  /**
   * 按配置是否开启导出
   */
  public static GeneratedArtifactDumper of(boolean enabled) {
    return of(enabled, LOGGER);
  }

  static GeneratedArtifactDumper of(boolean enabled, LabzenLogger logger) {
    return enabled ? new GeneratedArtifactDumper(true, logger) : DISABLED;
  }

  /**
   * 不导出任何产物的实例
   */
  public static GeneratedArtifactDumper disabled() {
    return DISABLED;
  }

  public boolean enabled() {
    return enabled;
  }

  /**
   * 导出生成本的身字节码
   *
   * @param className 生成类全名
   * @param bytes     类字节码
   */
  public void dumpClass(String className, byte[] bytes) {
    if (!enabled || bytes == null) {
      return;
    }
    write(className + ".class", bytes);
  }

  /**
   * 导出接口契约
   *
   * @param contract 接口契约
   */
  public void dumpContract(ControllerContract contract) {
    if (!enabled || contract == null) {
      return;
    }
    try {
      write(contract.beanName() + ".json", MAPPER.writerWithDefaultPrettyPrinter()
                                                 .writeValueAsBytes(describe(contract)));
    } catch (IOException | RuntimeException e) {
      logger.atWarn()
            .scene(LOGGER_SCENE_WEB_INIT)
            .status(Status.FIXME)
            .setCause(e)
            .log("Controller 契约导出失败：{}", contract.interfaceType().getName());
    }
  }

  private Map<String, Object> describe(ControllerContract contract) {
    Map<String, Object> payload = new LinkedHashMap<>();
    payload.put("interface", contract.interfaceType().getName());
    payload.put("beanName", contract.beanName());
    payload.put("service", contract.service().serviceType().getName());
    payload.put("serviceBeanName", contract.service().beanName());

    List<Map<String, Object>> endpoints = new ArrayList<>(contract.endpoints().size());
    for (EndpointModel endpoint : contract.endpoints()) {
      Map<String, Object> item = new LinkedHashMap<>();
      item.put("name", endpoint.method().getName());
      item.put("returnType", endpoint.method().getReturnType().getName());
      item.put("parameters", parameterTypeNames(endpoint));
      item.put("abandoned", endpoint.abandoned());
      item.put("callTarget", endpoint.customCall() ? endpoint.callTargetType().getName() : null);
      item.put("callTargetMethod", endpoint.customCall() ? endpoint.resolvedTargetMethodName() : null);
      endpoints.add(item);
    }
    payload.put("endpoints", endpoints);
    return payload;
  }

  private List<String> parameterTypeNames(EndpointModel endpoint) {
    List<String> names = new ArrayList<>();
    for (Class<?> type : endpoint.method().getParameterTypes()) {
      names.add(type.getName());
    }
    return names;
  }

  private void write(String fileName, byte[] content) {
    try {
      Files.createDirectories(ROOT);
      Files.write(ROOT.resolve(fileName), content);
      logger.atInfo()
            .scene(LOGGER_SCENE_WEB_INIT)
            .status(Status.IMPORTANT)
            .log("已导出实现物诊断产物：{}", ROOT.resolve(fileName).toAbsolutePath());
    } catch (IOException | RuntimeException e) {
      logger.atWarn()
            .scene(LOGGER_SCENE_WEB_INIT)
            .status(Status.FIXME)
            .setCause(e)
            .log("诊断产物写入失败：{}", fileName);
    }
  }
}
