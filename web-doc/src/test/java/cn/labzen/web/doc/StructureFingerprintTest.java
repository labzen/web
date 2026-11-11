package cn.labzen.web.doc;

import cn.labzen.web.doc.metadata.DocMetadata;
import cn.labzen.web.doc.metadata.FieldDoc;
import cn.labzen.web.doc.metadata.OperationDoc;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * T3.2 代码级验证：{@link StructureFingerprint} 运行时反射与元数据 operations 的比对。
 * 使用带 Spring 映射注解的测试 Controller 类（仅反射，不启动 Spring 上下文）。
 */
class StructureFingerprintTest {

  @Test
  void fromControllerReflectsMappingMethods() {
    String fp = StructureFingerprint.fromController(SampleController.class);
    assertTrue(fp.contains("list|GET|java.lang.String|java.lang.String"), "应反射出 list(GET) 签名");
    assertTrue(fp.contains("create|POST|java.lang.Long|java.lang.Boolean"), "应反射出 create(POST) 签名");
  }

  @Test
  void matchesWhenMetadataAlignedWithController() {
    DocMetadata meta = new DocMetadata();
    meta.setOperations(List.of(
        new OperationDoc("list", "", "列表", "GET", "java.lang.String",
            List.of(new FieldDoc("q", "java.lang.String", "查询", null))),
        new OperationDoc("create", "", "创建", "POST", "java.lang.Boolean",
            List.of(new FieldDoc("id", "java.lang.Long", "主键", null)))));
    assertTrue(StructureFingerprint.matches(meta, SampleController.class),
        "元数据 operations 与控制器方法签名一致应匹配");
  }

  @Test
  void mismatchesWhenMetadataDiverged() {
    DocMetadata meta = new DocMetadata();
    meta.setOperations(List.of(
        new OperationDoc("list", "", "列表", "GET", "java.lang.String",
            List.of(new FieldDoc("q", "java.lang.String", "查询", null))),
        // 控制器没有 remove 方法 → 元数据多出一个 operation → 不一致
        new OperationDoc("remove", "", "删除", "DELETE", "java.lang.Boolean", List.of())));
    assertFalse(StructureFingerprint.matches(meta, SampleController.class),
        "元数据比控制器多出未声明的 operation 应判定为不一致");
  }

  @Test
  void matchesReturnsTrueWhenEitherSideEmpty() {
    assertTrue(StructureFingerprint.matches(new DocMetadata(), PlainNoMappingController.class));
  }

  // ---- 测试夹具 ----

  static class SampleController {
    @org.springframework.web.bind.annotation.GetMapping("/list")
    public String list(String q) {
      return "";
    }

    @org.springframework.web.bind.annotation.PostMapping("/create")
    public Boolean create(Long id) {
      return Boolean.TRUE;
    }
  }

  static class PlainNoMappingController {
    public void ping() {
    }
  }
}
