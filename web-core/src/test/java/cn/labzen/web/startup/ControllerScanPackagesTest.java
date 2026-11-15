package cn.labzen.web.startup;

import cn.labzen.web.meta.WebCoreConfiguration;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;

import java.util.List;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 扫描包解析测试。
 */
class ControllerScanPackagesTest {

  @Test
  void splitsCommaSeparatedPackages() {
    Assertions.assertEquals(List.of("a.b", "c.d"), ControllerScanPackages.split(" a.b , c.d , ,"));
  }

  @Test
  void returnsEmptyForBlankInput() {
    Assertions.assertTrue(ControllerScanPackages.split("").isEmpty());
    Assertions.assertTrue(ControllerScanPackages.split("   ").isEmpty());
    Assertions.assertTrue(ControllerScanPackages.split(null).isEmpty());
  }

  @Test
  void prefersConfiguredPackages() {
    WebCoreConfiguration configuration = mock(WebCoreConfiguration.class);
    when(configuration.controllerScanPackages()).thenReturn("com.example.order,com.example.user");
    ConfigurableListableBeanFactory beanFactory = mock(ConfigurableListableBeanFactory.class);

    Assertions.assertEquals(List.of("com.example.order", "com.example.user"),
        ControllerScanPackages.resolve(configuration, beanFactory));
  }

  @Test
  void fallsBackToEmptyWhenAutoConfigurationPackagesAbsent() {
    WebCoreConfiguration configuration = mock(WebCoreConfiguration.class);
    when(configuration.controllerScanPackages()).thenReturn("");
    ConfigurableListableBeanFactory beanFactory = mock(ConfigurableListableBeanFactory.class);

    Assertions.assertTrue(ControllerScanPackages.resolve(configuration, beanFactory).isEmpty());
  }
}
