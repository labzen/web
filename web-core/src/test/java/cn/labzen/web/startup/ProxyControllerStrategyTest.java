package cn.labzen.web.startup;

import cn.labzen.web.api.response.result.Result;
import cn.labzen.web.startup.fixture.DemoController;
import cn.labzen.web.startup.fixture.DemoDto;
import cn.labzen.web.startup.fixture.DemoService;
import cn.labzen.web.startup.fixture.OtherService;
import cn.labzen.web.startup.model.ControllerContract;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;

/**
 * PROXY 实现策略测试。
 */
class ProxyControllerStrategyTest {

  private static final Result CREATED = result(201);

  private static final Result INFO = result(200);

  private static final Result HANDLED = result(202);

  private DefaultListableBeanFactory beanFactory;

  private DemoController controller;

  @BeforeEach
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
                                       ProxyControllerStrategy.materialize(contract, beanFactory));
    controller = (DemoController) beanFactory.getBean(contract.beanName());
  }

  @Test
  void registersBeanWithControllerInterfaceType() {
    Assertions.assertSame(controller, beanFactory.getBean(DemoController.class));
    Assertions.assertTrue(controller instanceof DemoController);
  }

  @Test
  void declaresControllerInterfaceAsPredictedBeanType() {
    DefaultListableBeanFactory factory = new DefaultListableBeanFactory();
    ControllerContract contract = ControllerContractResolver.resolve(DemoController.class, "");
    factory.registerBeanDefinition(contract.beanName(),
                                   ProxyControllerStrategy.materialize(contract, factory));

    Assertions.assertEquals(DemoController.class, factory.getType(contract.beanName()));
    Assertions.assertEquals("demoController", contract.beanName());
  }

  @Test
  void forwardsInvocationToServiceResolvedByType() {
    Assertions.assertSame(CREATED, controller.create(new DemoDto()));
    Assertions.assertSame(INFO, controller.info(1L));
  }

  @Test
  void forwardsInvocationToDeclaredCallTarget() {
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
