package cn.labzen.web.meta;

/**
 * Controller 启动期实现方式。
 */
public enum ControllerImplementMode {

  /**
   * JDK 动态代理
   */
  PROXY,

  /**
   * ByteBuddy 生成子类
   */
  SUBCLASS
}
