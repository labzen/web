package cn.labzen.web.startup.fixture;

import cn.labzen.web.api.response.result.Result;

import java.util.List;

/**
 * 业务服务测试夹具，方法签名与标准端点一致。
 */
public class DemoService {

  public Result create(DemoDto resource) {
    return null;
  }

  public Result edit(Long id, DemoDto resource) {
    return null;
  }

  public Result remove(Long id) {
    return null;
  }

  public Result removes(List<Long> ids) {
    return null;
  }

  public Result info(Long id) {
    return null;
  }

  public Result find(DemoDto resource) {
    return null;
  }
}
