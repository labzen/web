package cn.labzen.web.startup.fixture;

import cn.labzen.web.api.annotation.LabzenRestController;
import cn.labzen.web.api.response.result.Result;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;

/**
 * 未继承 LabzenController 子接口的测试夹具。
 */
@LabzenRestController
@RequestMapping("loose")
public interface LooseController {

  @GetMapping
  Result ping();
}
