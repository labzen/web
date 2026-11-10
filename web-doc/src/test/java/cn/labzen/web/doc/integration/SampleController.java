package cn.labzen.web.doc.integration;

import cn.labzen.web.api.doc.LabzenApiDoc;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 集成测试用示例控制器：方法名（find / create / demo）与 {@link SampleControllerDoc} 元数据对齐，
 * 由 web-doc 运行时将 APT 元数据描述合并进 SpringDoc 反射结果。
 */
@RestController
@RequestMapping("/sample")
@LabzenApiDoc(SampleControllerDoc.class)
public class SampleController {

  @GetMapping
  public Object find(@RequestParam(required = false) String keyword) {
    return null;
  }

  @PostMapping
  public Object create(@RequestBody Object resource) {
    return null;
  }

  @GetMapping("/demo")
  public String demo() {
    return "";
  }
}
