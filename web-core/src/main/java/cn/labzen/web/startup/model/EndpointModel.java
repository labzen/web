package cn.labzen.web.startup.model;

import java.lang.reflect.Method;

/**
 * 端点模型。
 *
 * @param method            接口方法，实现物的方法签名与注解均以它为来源
 * @param callTargetType    {@code @Call} 指定的目标类型，未指定时为 {@code void.class}
 * @param callTargetMethod  {@code @Call} 指定的目标方法名，未指定时为空串
 * @param abandoned         是否被 {@code @Abandoned} 标记，标记后不注册请求映射
 */
public record EndpointModel(Method method,
                            Class<?> callTargetType,
                            String callTargetMethod,
                            boolean abandoned) {

  /**
   * 是否指定了自定义调用目标
   */
  public boolean customCall() {
    return callTargetType != null && callTargetType != void.class;
  }

  /**
   * 目标方法名，未指定 {@code @Call.method} 时与方法名相同
   */
  public String resolvedTargetMethodName() {
    return (callTargetMethod == null || callTargetMethod.isBlank())
        ? method.getName()
        : callTargetMethod;
  }
}
