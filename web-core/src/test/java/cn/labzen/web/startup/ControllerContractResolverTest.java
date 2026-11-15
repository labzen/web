package cn.labzen.web.startup;

import cn.labzen.web.startup.fixture.DemoController;
import cn.labzen.web.startup.fixture.DemoService;
import cn.labzen.web.startup.fixture.LooseController;
import cn.labzen.web.startup.fixture.OtherService;
import cn.labzen.web.startup.model.ControllerContract;
import cn.labzen.web.startup.model.EndpointModel;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;

import java.util.Set;
import java.util.stream.Collectors;

/**
 * Controller 接口契约解析测试。
 */
class ControllerContractResolverTest {

  @Test
  void resolvesServiceTypeFromGenericArguments() {
    ControllerContract contract = ControllerContractResolver.resolve(DemoController.class, "");

    Assertions.assertEquals(DemoService.class, contract.service().serviceType());
    Assertions.assertEquals("demoController", contract.beanName());
  }

  @Test
  void collectsInheritedAndDeclaredEndpoints() {
    ControllerContract contract = ControllerContractResolver.resolve(DemoController.class, "");

    Set<String> names = contract.endpoints()
                                .stream()
                                .map(endpoint -> endpoint.method().getName())
                                .collect(Collectors.toSet());
    Assertions.assertEquals(Set.of("create", "edit", "remove", "removes", "info", "find", "custom"), names);
  }

  @Test
  void marksAbandonedEndpoint() {
    ControllerContract contract = ControllerContractResolver.resolve(DemoController.class, "");

    EndpointModel remove = findEndpoint(contract, "remove");
    Assertions.assertTrue(remove.abandoned());
  }

  @Test
  void resolvesCallTarget() {
    ControllerContract contract = ControllerContractResolver.resolve(DemoController.class, "");

    EndpointModel custom = findEndpoint(contract, "custom");
    Assertions.assertTrue(custom.customCall());
    Assertions.assertEquals(OtherService.class, custom.callTargetType());
    Assertions.assertEquals("handle", custom.resolvedTargetMethodName());
  }

  @Test
  void defaultsTargetMethodNameToEndpointName() {
    ControllerContract contract = ControllerContractResolver.resolve(DemoController.class, "");

    EndpointModel create = findEndpoint(contract, "create");
    Assertions.assertFalse(create.customCall());
    Assertions.assertEquals("create", create.resolvedTargetMethodName());
  }

  @Test
  void keepsConfiguredServiceBeanName() {
    ControllerContract contract = ControllerContractResolver.resolve(DemoController.class, "demoService");

    Assertions.assertEquals("demoService", contract.service().beanName());
    Assertions.assertTrue(contract.service().beanNameSpecified());
  }

  @Test
  void rejectsInterfaceWithoutLabzenControllerInheritance() {
    ControllerContractException exception = Assertions.assertThrows(ControllerContractException.class,
        () -> ControllerContractResolver.resolve(LooseController.class, ""));

    Assertions.assertTrue(exception.getMessage().contains("LabzenController"));
  }

  private EndpointModel findEndpoint(ControllerContract contract, String methodName) {
    return contract.endpoints()
                   .stream()
                   .filter(endpoint -> endpoint.method().getName().equals(methodName))
                   .findFirst()
                   .orElseThrow();
  }
}
