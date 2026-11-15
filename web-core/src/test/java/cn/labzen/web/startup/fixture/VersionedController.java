package cn.labzen.web.startup.fixture;

import cn.labzen.web.api.annotation.LabzenRestController;
import cn.labzen.web.api.annotation.MappingVersion;
import cn.labzen.web.api.controller.SimplestController;
import cn.labzen.web.api.response.result.Result;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;

/**
 * 版本声明测试夹具：类级版本由未标注的方法继承，方法级版本优先。
 */
@LabzenRestController
@RequestMapping("versioned")
@MappingVersion(3)
public interface VersionedController extends SimplestController<DemoService> {

  @PostMapping("upgrade")
  Result upgrade(@RequestParam("id") Long id);

  @MappingVersion(8)
  @PostMapping("legacy")
  Result legacy(@RequestParam("id") Long id);
}
