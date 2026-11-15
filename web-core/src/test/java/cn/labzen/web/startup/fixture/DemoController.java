package cn.labzen.web.startup.fixture;

import cn.labzen.web.api.annotation.Abandoned;
import cn.labzen.web.api.annotation.Call;
import cn.labzen.web.api.annotation.LabzenRestController;
import cn.labzen.web.api.controller.StandardController;
import cn.labzen.web.api.response.result.Result;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * 业务 Controller 测试夹具。
 */
@LabzenRestController
@RequestMapping("demo")
public interface DemoController extends StandardController<DemoService, DemoDto, Long> {

  @Abandoned
  @Override
  Result remove(Long id);

  @Call(target = OtherService.class, method = "handle")
  @PostMapping("custom/{id}")
  Result custom(@PathVariable Long id);
}
