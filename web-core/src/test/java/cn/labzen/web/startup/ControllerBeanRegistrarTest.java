package cn.labzen.web.startup;

import cn.labzen.logger.kernel.LabzenLogger;
import cn.labzen.web.meta.ControllerImplementMode;
import cn.labzen.web.meta.WebCoreConfiguration;
import cn.labzen.web.startup.fixture.DemoController;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.beans.factory.support.RootBeanDefinition;

import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Controller 接口实现注册测试。
 * <p>
 * 日志器以深度桩替身注入，避免依赖运行时的日志配置初始化。
 */
class ControllerBeanRegistrarTest {

  private static final String FIXTURE_PACKAGE = "cn.labzen.web.startup.fixture";

  private DefaultListableBeanFactory beanFactory;

  private WebCoreConfiguration configuration;

  private LabzenLogger logger;

  @BeforeEach
  void setUp() {
    beanFactory = new DefaultListableBeanFactory();
    logger = mock(LabzenLogger.class, RETURNS_DEEP_STUBS);
    configuration = mock(WebCoreConfiguration.class);
    when(configuration.enableStartupInitialize()).thenReturn(true);
    when(configuration.controllerScanPackages()).thenReturn(FIXTURE_PACKAGE);
    when(configuration.controllerStrictValidation()).thenReturn(false);
    when(configuration.controllerImplementMode()).thenReturn(ControllerImplementMode.PROXY);
  }

  @Test
  void registersImplementationsOfAnnotatedInterfaces() {
    int registered = ControllerBeanRegistrar.register(configuration, beanFactory, logger);

    Assertions.assertEquals(2, registered, "合法接口各产出一个实现物，非法接口被跳过");
    Assertions.assertTrue(beanFactory.containsBeanDefinition("demoController"));
    Assertions.assertTrue(beanFactory.containsBeanDefinition("versionedController"));
    Assertions.assertInstanceOf(DemoController.class, beanFactory.getBean("demoController"));
  }

  @Test
  void failsStartupOnInvalidInterfaceWhenStrict() {
    when(configuration.controllerStrictValidation()).thenReturn(true);

    Assertions.assertThrows(ControllerContractException.class,
                            () -> ControllerBeanRegistrar.register(configuration, beanFactory, logger));
  }

  @Test
  void registersSubclassImplementationWhenModeIsSubclass() {
    when(configuration.controllerImplementMode()).thenReturn(ControllerImplementMode.SUBCLASS);
    when(configuration.controllerImplementClassSuffix()).thenReturn("RegImpl");

    int registered = ControllerBeanRegistrar.register(configuration, beanFactory, logger);

    Assertions.assertEquals(2, registered);
    Object bean = beanFactory.getBean("demoController");
    Assertions.assertInstanceOf(DemoController.class, bean);
    Assertions.assertEquals("cn.labzen.web.startup.fixture.DemoControllerRegImpl", bean.getClass().getName());
  }

  @Test
  void skipsWhenStartupInitializeDisabled() {
    when(configuration.enableStartupInitialize()).thenReturn(false);

    Assertions.assertEquals(0, ControllerBeanRegistrar.register(configuration, beanFactory, logger));
    Assertions.assertFalse(beanFactory.containsBeanDefinition("demoController"));
  }

  @Test
  void keepsExistingBeanOfSameName() {
    beanFactory.registerBeanDefinition("demoController", new RootBeanDefinition(Object.class));

    int registered = ControllerBeanRegistrar.register(configuration, beanFactory, logger);

    Assertions.assertEquals(1, registered, "同名 Bean 已存在时不覆盖，仅注册其余接口");
    Assertions.assertEquals(Object.class, beanFactory.getType("demoController"));
  }
}
