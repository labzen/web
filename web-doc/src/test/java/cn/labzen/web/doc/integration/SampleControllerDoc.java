package cn.labzen.web.doc.integration;

import cn.labzen.web.api.doc.ApiDocMetadata;

/**
 * 模拟 APT 生成的元数据类（与 {@code DocJsonWriter} 输出格式一致），内含 T2.9 标准接口文档目录文案，
 * 用于验证 APT 元数据经 web-doc 运行时合并后，能正确出现在 {@code /v3/api-docs} 中。
 */
public class SampleControllerDoc implements ApiDocMetadata {

  public static final int SCHEMA_VERSION = 1;

  public static final String JSON = """
      {
        "schemaVersion": 1,
        "controller": "SampleController",
        "description": "示例控制器",
        "fingerprint": "fp-sample-1",
        "operations": [
          {
            "name": "find",
            "summary": "分页查询资源列表",
            "description": "以资源对象的各字段作为可选过滤条件进行分页查询，返回分页结果",
            "httpMethod": "GET",
            "returnType": "java.lang.Object",
            "parameters": [
              { "name": "keyword", "type": "java.lang.String", "description": "查询关键字（可选过滤）" }
            ]
          },
          {
            "name": "create",
            "summary": "创建资源",
            "description": "在当前资源集合下创建一个新资源",
            "httpMethod": "POST",
            "returnType": "java.lang.Object",
            "parameters": [
              { "name": "resource", "type": "java.lang.Object", "description": "待创建的资源对象" }
            ]
          },
          {
            "name": "demo",
            "summary": "",
            "description": "这是一个自定义方法的Javadoc描述",
            "httpMethod": "GET",
            "returnType": "java.lang.String",
            "parameters": []
          }
        ],
        "schemas": {}
      }
      """;
}
