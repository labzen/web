package cn.labzen.web.startup;

/**
 * Controller 接口契约不合法时抛出的异常。
 * <p>
 * 在 {@code web.core.controller.strict-validation=true} 时使启动失败，关闭时降级为告警并跳过该接口。
 */
public class ControllerContractException extends RuntimeException {

  public ControllerContractException(String message) {
    super(message);
  }
}
