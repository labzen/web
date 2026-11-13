package cn.labzen.web.apt.definition;

/**
 * 注解处理器支持的 {@code -A} 编译参数。
 */
public final class ProcessorOptions {

  /**
   * 指定 labzen.web.config 所在目录
   */
  public static final String CONFIG_DIR = "labzen.web.config";

  /**
   * 是否把生成的源码副本写入 target/labzen-dump/
   */
  public static final String DUMP_SOURCE = "labzen.web.processor.dump";

  private ProcessorOptions() {
  }
}
