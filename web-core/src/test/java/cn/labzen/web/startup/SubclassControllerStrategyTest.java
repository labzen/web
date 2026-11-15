package cn.labzen.web.startup;

import cn.labzen.web.api.response.result.Result;
import cn.labzen.web.startup.fixture.DemoController;
import cn.labzen.web.startup.fixture.DemoDto;
import cn.labzen.web.startup.fixture.DemoService;
import cn.labzen.web.startup.fixture.OtherService;
import cn.labzen.web.startup.model.ControllerContract;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

/**
 * SUBCLASS 实现策略测试。
 * <p>
 * 生成类名在同一类加载器内唯一，因此整体只生成一次。
 */
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class SubclassControllerStrategyTest {

  private static final String SUFFIX = "Spec";

  private static final Result CREATED = result(201);

  private static final Result INFO = result(200);

  private static final Result HANDLED = result(202);

  private DefaultListableBeanFactory beanFactory;

  private DemoController controller;

  @BeforeAll
  void setUp() {
    beanFactory = new DefaultListableBeanFactory();
    beanFactory.registerSingleton("demoService", new DemoService() {

      @Override
      public Result create(DemoDto resource) {
        return CREATED;
      }

      @Override
      public Result info(Long id) {
        return INFO;
      }

      @Override
      public Result remove(Long id) {
        throw new IllegalStateException("服务异常");
      }
    });
    beanFactory.registerSingleton("otherService", new OtherService() {

      @Override
      public Result handle(Long id) {
        return HANDLED;
      }
    });

    ControllerContract contract = ControllerContractResolver.resolve(DemoController.class, "");
    beanFactory.registerBeanDefinition(contract.beanName(),
                                       SubclassControllerStrategy.materialize(contract,
                                                                              beanFactory,
                                                                              SUFFIX,
                                                                              GeneratedArtifactDumper.disabled()));
    controller = (DemoController) beanFactory.getBean(contract.beanName());
  }

  @Test
  void namesGeneratedClassWithConfiguredSuffix() {
    Assertions.assertEquals("cn.labzen.web.startup.fixture.DemoController" + SUFFIX,
                            controller.getClass().getName());
    Assertions.assertEquals("cn.labzen.web.startup.fixture", controller.getClass().getPackageName());
  }

  @Test
  void fallsBackToDefaultSuffixWhenBlank() {
    Assertions.assertEquals("cn.labzen.web.startup.fixture.DemoControllerImpl",
                            SubclassControllerStrategy.className(DemoController.class, " "));
    Assertions.assertEquals("cn.labzen.web.startup.fixture.DemoControllerProxy",
                            SubclassControllerStrategy.className(DemoController.class, "Proxy"));
  }

  @Test
  void implementsControllerInterfaceInSameClassLoader() {
    Assertions.assertInstanceOf(DemoController.class, controller);
    Assertions.assertSame(DemoController.class.getClassLoader(), controller.getClass().getClassLoader());
  }

  @Test
  void dispatchesLikeProxyStrategy() {
    Assertions.assertSame(CREATED, controller.create(new DemoDto()));
    Assertions.assertSame(INFO, controller.info(1L));
    Assertions.assertSame(HANDLED, controller.custom(2L));
  }

  @Test
  void rethrowsServiceException() {
    IllegalStateException exception = Assertions.assertThrows(IllegalStateException.class,
                                                              () -> controller.remove(1L));

    Assertions.assertEquals("服务异常", exception.getMessage());
  }

  private static Result result(int code) {
    return new Result() {

      @Override
      public int code() {
        return code;
      }

      @Override
      public String message() {
        return "ok";
      }

      @Override
      public Object value() {
        return code;
      }
    };
  }
}
