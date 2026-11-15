package cn.labzen.web.startup.model;

import cn.labzen.tool.util.Strings;

import java.util.List;

/**
 * Controller 接口契约。
 * <p>
 * 一次解析的结果，供发现、校验与两种实现策略共享，避免重复反射。
 *
 * @param interfaceType 业务 Controller 接口
 * @param service       业务服务目标
 * @param endpoints     端点列表，按方法名排序
 */
public record ControllerContract(Class<?> interfaceType,
                                 ServiceTarget service,
                                 List<EndpointModel> endpoints) {

  /**
   * Bean 名：接口简单名首字母小写
   */
  public String beanName() {
    return Strings.camelCase(interfaceType.getSimpleName());
  }
}
