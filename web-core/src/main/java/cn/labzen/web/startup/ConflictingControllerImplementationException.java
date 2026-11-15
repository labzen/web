package cn.labzen.web.startup;

/**
 * 编译期与启动期两套 Controller 实现同时存在时抛出的异常。
 * <p>
 * 抛出后应用启动终止，避免两套实现映射同一请求路径。异常消息包含完整的命中清单与处置建议，
 * 便于在启动失败日志中直接定位。
 */
public class ConflictingControllerImplementationException extends RuntimeException {

  public ConflictingControllerImplementationException(String message) {
    super(message);
  }
}
