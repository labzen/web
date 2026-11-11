package cn.labzen.web.doc.realapi;

import cn.labzen.web.api.doc.LabzenApiDoc;
import cn.labzen.web.api.response.result.FileResult;
import cn.labzen.web.api.response.result.Result;
import cn.labzen.web.api.response.result.Results;
import cn.labzen.web.api.response.result.ValueResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.File;
import java.math.BigDecimal;

/**
 * 商品接口（真实业务控制器示例）：用于验证 web-doc 在真实 Spring 上下文中的自动装配、
 * 响应信封（Result 返回经信封合成呈现 code/message/value，value 为任意业务对象）与文件下载（二进制流）呈现。
 */
@RestController
@RequestMapping("/realapi/product")
@LabzenApiDoc(ProductControllerDoc.class)
public class ProductController {

  @GetMapping("/{id}")
  public Product get(@PathVariable Long id) {
    return new Product(id, "示例商品", Product.Status.ON_SALE, BigDecimal.valueOf(9900));
  }

  @GetMapping("/download")
  public Result download() {
    return Results.file(new File("/tmp/example.pdf"));
  }

  @GetMapping("/wrapped")
  public Result wrapped() {
    Product product = new Product(1L, "示例商品", Product.Status.ON_SALE, BigDecimal.valueOf(9900));
    return new ValueResult(200, product, null);
  }
}
