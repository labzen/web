package cn.labzen.web.apt;

/**
 * 延迟处理的控制器，记录重试次数以避免无限延迟。
 * <p>
 * 只保留全限定名，类型元素在每次重试时由当前轮次重新解析。
 *
 * @param qualifiedName 控制器接口全限定名
 * @param retries       已重试次数
 */
public record DeferredController(String qualifiedName, int retries) {

  /**
   * 最大重试次数，超过此次数后不再重试，仅以 WARNING 报告并跳过该控制器
   */
  public static final int MAX_RETRIES = 3;

  public DeferredController(String qualifiedName) {
    this(qualifiedName, 0);
  }

  /**
   * 返回重试次数 +1 的新实例
   */
  public DeferredController incrementRetry() {
    return new DeferredController(qualifiedName, retries + 1);
  }

  /**
   * 是否还可以重试
   */
  public boolean canRetry() {
    return retries < MAX_RETRIES;
  }
}
