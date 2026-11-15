package cn.labzen.web.startup;

import cn.labzen.web.api.annotation.Abandoned;
import cn.labzen.web.api.controller.StandardController;
import cn.labzen.web.startup.fixture.DemoController;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.PostMapping;

import java.lang.reflect.Method;
import java.lang.reflect.Proxy;

/**
 * 实现物方法到接口方法的解析测试。
 */
class ControllerMethodResolverTest {

  private static Class<?> proxyType() {
    return Proxy.newProxyInstance(DemoController.class.getClassLoader(),
                                  new Class<?>[]{DemoController.class},
                                  (proxy, method, args) -> null)
                .getClass();
  }

  @Test
  void keepsInterfaceMethodAsIs() throws NoSuchMethodException {
    Method method = DemoController.class.getMethod("custom", Long.class);

    Assertions.assertSame(method, ControllerMethodResolver.resolve(DemoController.class, method));
  }

  @Test
  void resolvesRedefinedEndpointToMostSpecificInterfaceMethod() throws NoSuchMethodException {
    Class<?> proxyType = proxyType();
    Method proxyMethod = proxyType.getMethod("remove", Object.class);

    Method endpoint = ControllerMethodResolver.resolve(proxyType, proxyMethod);

    Assertions.assertNotNull(endpoint);
    Assertions.assertEquals(DemoController.class, endpoint.getDeclaringClass());
    Assertions.assertTrue(AnnotatedElementUtils.hasAnnotation(endpoint, Abandoned.class), "应还原到标注弃用的接口方法");
  }

  @Test
  void resolvesInheritedEndpointToDeclaringParentInterface() throws NoSuchMethodException {
    Class<?> proxyType = proxyType();
    Method proxyMethod = proxyType.getMethod("create", Object.class);

    Method endpoint = ControllerMethodResolver.resolve(proxyType, proxyMethod);

    Assertions.assertNotNull(endpoint);
    Assertions.assertEquals(StandardController.class, endpoint.getDeclaringClass());
    Assertions.assertTrue(AnnotatedElementUtils.hasAnnotation(endpoint, PostMapping.class), "应还原到声明映射的父接口方法");
  }

  @Test
  void resolvesControllerInterfaceFromImplementationType() {
    Assertions.assertEquals(DemoController.class, ControllerMethodResolver.resolveControllerType(proxyType()));
    Assertions.assertEquals(DemoController.class, ControllerMethodResolver.resolveControllerType(DemoController.class));
    Assertions.assertEquals(String.class, ControllerMethodResolver.resolveControllerType(String.class));
  }

  @Test
  void returnsNullForMethodsWithoutInterfaceCounterpart() throws NoSuchMethodException {
    Method toString = Object.class.getMethod("toString");

    Assertions.assertNull(ControllerMethodResolver.resolve(proxyType(), toString));
    Assertions.assertFalse(ControllerMethodResolver.isLabzenController(String.class));
  }
}
