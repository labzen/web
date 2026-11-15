package cn.labzen.web.apt;

import cn.labzen.web.api.annotation.Abandoned;
import cn.labzen.web.api.annotation.Call;
import cn.labzen.web.api.annotation.LabzenRestController;
import cn.labzen.web.api.annotation.MappingVersion;
import cn.labzen.web.api.controller.FileController;
import cn.labzen.web.api.controller.StandardController;
import cn.labzen.web.api.response.result.Result;
import cn.labzen.web.apt.service.MenuDto;
import cn.labzen.web.apt.service.MenuRealm;
import cn.labzen.web.apt.service.RoleRealm;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.*;

import jakarta.annotation.Nonnull;

@Validated
@RestController("abc")
@RequestMapping(value = "system/demo/test", produces = {"application/vnd.app.v1+json"})
//@LabzenRestController
public interface MenuController extends StandardController<MenuRealm, MenuDto, Long>, FileController<MenuDto> {

  @Override
  @MappingVersion(4)
  @Call(target = RoleRealm.class, method = "add")
  @Nonnull
  Result create(MenuDto resource);

  @Nonnull
  @Override
  @Abandoned
  Result remove(Long id);

  /**
   * 这里定义了一个快速入口
   */
  @PostMapping("/recache/{id}")
  Result recache(@PathVariable Long id);

  @GetMapping("/demo")
  Result demo(@RequestParam(value = "id", required = false) String sourceId);
}
