package cn.labzen.web.doc.realapi;

import cn.labzen.web.api.doc.ApiDocMetadata;

/**
 * 模拟 APT 生成的商品接口元数据（与 {@code DocJsonWriter} 输出格式一致），用于验证字段级中文描述 /
 * 枚举释义 / 字段约束经 web-doc 合并后，真实出现在 {@code /v3/api-docs}：响应信封以 {@code value}
 * 承载业务数据、文件下载接口呈现为二进制流。
 */
public class ProductControllerDoc implements ApiDocMetadata {

  public static final int SCHEMA_VERSION = 1;

  public static final String JSON = """
      {
        "schemaVersion": 1,
        "controller": "ProductController",
        "description": "商品接口",
        "fingerprint": "fp-product-1",
        "operations": [
          {
            "name": "get",
            "summary": "获取商品详情",
            "description": "按主键查询单个商品的完整信息",
            "httpMethod": "GET",
            "returnType": "cn.labzen.web.api.response.result.Result",
            "parameters": [
              { "name": "id", "type": "java.lang.Long", "description": "商品主键" }
            ]
          },
          {
            "name": "download",
            "summary": "下载商品附件",
            "description": "以二进制流返回商品附件文件",
            "httpMethod": "GET",
            "returnType": "cn.labzen.web.api.response.result.FileResult",
            "parameters": []
          }
        ],
        "schemas": {
          "cn.labzen.web.doc.realapi.Product": {
            "description": "商品实体",
            "fields": [
              { "name": "id", "type": "java.lang.Long", "description": "商品主键" },
              { "name": "name", "type": "java.lang.String", "description": "商品名称（2-64 个字符）",
                "constraints": { "minLength": 2, "maxLength": 64 } },
              { "name": "status", "type": "cn.labzen.web.doc.realapi.Product$Status", "description": "商品状态" },
              { "name": "price", "type": "java.math.BigDecimal", "description": "单价（单位：分）",
                "constraints": { "minimum": 0 } }
            ],
            "enumValues": [
              { "value": "ON_SALE", "description": "上架" },
              { "value": "OFF_SHELF", "description": "下架" }
            ]
          }
        }
      }
      """;
}
