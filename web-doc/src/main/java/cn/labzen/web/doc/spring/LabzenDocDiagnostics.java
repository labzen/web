package cn.labzen.web.doc.spring;

import cn.labzen.logger.Loggers;
import cn.labzen.logger.kernel.LabzenLogger;
import cn.labzen.logger.kernel.enums.Status;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingClass;
import org.springframework.context.annotation.Bean;

import static cn.labzen.web.api.definition.Constants.LOGGER_SCENE_WEB_INIT;

/**
 * SpringDoc 缺席时的接入诊断。
 * <p>
 * 由 {@code AutoConfiguration.imports} 登记，仅在 classpath 不含 SpringDoc 时装载，输出依赖提示，
 * 不注册任何 web-doc 业务 Bean。
 */
@ConditionalOnMissingClass("org.springdoc.core.customizers.OperationCustomizer")
public class LabzenDocDiagnostics {

  public static final String HINT = "web-doc 未启用：classpath 缺少 SpringDoc"
      + "（org.springdoc.core.customizers.OperationCustomizer）。"
      + "请引入 org.springdoc:springdoc-openapi-starter-webmvc-api 后重启；"
      + "如无需 API 文档，可设置 web.doc.enabled=false。";

  private final LabzenLogger logger = Loggers.getLogger(LabzenDocDiagnostics.class);

  @Bean
  public InitializingBean webDocDiagnosticsReporter() {
    return () -> logger.atWarn()
                       .status(Status.FIXME)
                       .scene(LOGGER_SCENE_WEB_INIT)
                       .log(HINT);
  }
}
