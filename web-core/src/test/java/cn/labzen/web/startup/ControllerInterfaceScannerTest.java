package cn.labzen.web.startup;

import cn.labzen.web.api.controller.StandardController;
import cn.labzen.web.startup.fixture.DemoController;
import cn.labzen.web.startup.fixture.DemoService;
import cn.labzen.web.startup.fixture.LooseController;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

/**
 * Controller 接口扫描测试。
 */
class ControllerInterfaceScannerTest {

  private static final String FIXTURE_PACKAGE = "cn.labzen.web.startup.fixture";

  @Test
  void scansOnlyAnnotatedInterfaces() {
    Set<Class<?>> types = ControllerInterfaceScanner.scan(List.of(FIXTURE_PACKAGE),
                                                          getClass().getClassLoader());

    Assertions.assertTrue(types.contains(DemoController.class), "应发现标注注解的接口");
    Assertions.assertTrue(types.contains(LooseController.class), "未继承父接口的接口也应被发现");
    Assertions.assertFalse(types.contains(DemoService.class), "普通类不应被发现");
    Assertions.assertFalse(types.contains(StandardController.class), "框架接口不在扫描包内");
  }

  @Test
  void returnsEmptyWhenNoPackages() {
    Assertions.assertTrue(ControllerInterfaceScanner.scan(List.of(), getClass().getClassLoader()).isEmpty());
  }
}
