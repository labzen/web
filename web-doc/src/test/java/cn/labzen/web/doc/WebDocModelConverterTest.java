package cn.labzen.web.doc;

import cn.labzen.web.api.doc.ApiDocMetadata;
import cn.labzen.web.api.doc.LabzenApiDoc;
import cn.labzen.web.doc.spring.WebDocModelConverter;
import cn.labzen.web.doc.spring.WebDocProperties;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.oas.models.media.Schema;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Type;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * {@link WebDocModelConverter} 委派链产出基础 schema 后，按元数据补齐属性描述并补回缺失字段。
 * 不启动 Spring 上下文（以桩 {@link ModelConverterContext} 与链桩代替）。
 */
class WebDocModelConverterTest {

  private static final ApiDocMetadataResolver RESOLVER = new ApiDocMetadataResolver();
  private static final MetadataRepository REPOSITORY = new MetadataRepository(RESOLVER, List.of(DocController.class));
  private static final WebDocProperties CONFIGURATION = new WebDocProperties();
  private static final WebDocMerger MERGER = new WebDocMerger();
  private static final WebDocModelConverter CONVERTER =
      new WebDocModelConverter(REPOSITORY, CONFIGURATION, MERGER);

  @Test
  void enrichesSchemaFromMetadataAndAddsMissingField() {
    AnnotatedType type = new AnnotatedType().type(SampleDto.class);
    Iterator<ModelConverter> chain = List.of(baseConverter()).iterator();

    Schema result = CONVERTER.resolve(type, new StubContext(), chain);

    assertNotNull(result);
    Map<String, Schema> props = result.getProperties();
    assertEquals("示例DTO", result.getDescription());
    assertEquals("主键", props.get("id").getDescription());
    assertEquals("名称", props.get("name").getDescription());
    assertTrue(props.containsKey("extra"), "元数据声明但基础 schema 缺失的字段应被补回");
  }

  @Test
  void returnsBaseSchemaWhenNoMetadataMatch() {
    AnnotatedType type = new AnnotatedType().type(UnknownDto.class);
    Iterator<ModelConverter> chain = List.of(baseConverter()).iterator();
    Schema result = CONVERTER.resolve(type, new StubContext(), chain);
    assertNotNull(result);
    Map<String, Schema> props = result.getProperties();
    assertEquals("integer", props.get("id").getType());
  }

  private static ModelConverter baseConverter() {
    return new ModelConverter() {
      @Override
      public Schema resolve(AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
        Map<String, Schema> props = new LinkedHashMap<>();
        props.put("id", new Schema().type("integer"));
        props.put("name", new Schema().type("string"));
        return new Schema().type("object").properties(props);
      }
    };
  }

  /** 最小 {@link ModelConverterContext} 桩，仅满足接口方法签名。 */
  static class StubContext implements ModelConverterContext {
    @Override
    public void defineModel(String name, Schema schema) {
    }

    @Override
    public void defineModel(String name, Schema schema, AnnotatedType annotatedType, String s) {
    }

    @Override
    public void defineModel(String name, Schema schema, Type type, String s) {
    }

    @Override
    public Schema resolve(AnnotatedType type) {
      return null;
    }

    @Override
    public Map<String, Schema> getDefinedModels() {
      return new LinkedHashMap<>();
    }

    @Override
    public Iterator<ModelConverter> getConverters() {
      return Collections.emptyIterator();
    }
  }

  // ---- 测试夹具 ----

  static class UnknownDto {
    public Long id;
  }

  @LabzenApiDoc(SampleDtoDoc.class)
  static class DocController {
  }

  static class SampleDtoDoc implements ApiDocMetadata {
    public static final int SCHEMA_VERSION = 1;
    public static final String JSON = """
        {
          "schemaVersion": 1,
          "controller": "DocController",
          "description": "",
          "fingerprint": "",
          "operations": [],
          "schemas": {
            "cn.labzen.web.doc.SampleDto": {
              "type": "cn.labzen.web.doc.SampleDto",
              "description": "示例DTO",
              "fields": [
                { "name": "id", "type": "java.lang.Long", "description": "主键" },
                { "name": "name", "type": "java.lang.String", "description": "名称" },
                { "name": "extra", "type": "java.lang.String", "description": "附加" }
              ]
            }
          }
        }
        """;
  }
}
