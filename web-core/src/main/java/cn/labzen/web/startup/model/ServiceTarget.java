package cn.labzen.web.startup.model;

/**
 * 业务服务目标。
 *
 * @param serviceType 业务服务类型，来自 Controller 接口继承链上的泛型实参
 * @param beanName    指定的 Bean 名，为空时按类型解析
 */
public record ServiceTarget(Class<?> serviceType, String beanName) {

  public boolean beanNameSpecified() {
    return beanName != null && !beanName.isBlank();
  }
}
