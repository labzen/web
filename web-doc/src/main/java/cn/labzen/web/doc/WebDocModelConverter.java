package cn.labzen.web.doc;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverter;
import io.swagger.v3.core.converter.ModelConverterContext;
import io.swagger.v3.oas.models.media.Schema;

import org.springframework.core.Ordered;

import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Iterator;

/**
 * web-doc 的自定义 {@code ModelConverter}（T3.6，SpringDoc 2.8 Bean 式注册）。
 * <p>
 * 由 {@link LabzenDocAutoConfiguration} 声明为 Spring Bean，SpringDoc 的 {@code ModelConverterRegistrar}
 * 自动收集进转换链，无需手动 {@code addConverter}。本转换器位于链首（最高优先级），先委派链中后续转换器
 * （含 SpringDoc 默认的 Jackson 转换器）产出完整 {@code Schema}，再按 {@code web.doc.merge-policy}
 * 用 APT 元数据补齐属性描述、补回元数据声明但反射侧缺失的字段。
 * <p>
 * 由于默认转换器在 {@code resolve} 时已把模型登记进 {@link ModelConverterContext} 并就地返回同一 Schema 实例，
 * 此处对返回实例的就地改写会同步体现在 {@code components.schemas} 中。
 */
public class WebDocModelConverter implements ModelConverter, Ordered {

  private final MetadataRepository repository;
  private final WebDocConfiguration configuration;
  private final WebDocMerger merger;

  public WebDocModelConverter(MetadataRepository repository, WebDocConfiguration configuration, WebDocMerger merger) {
    this.repository = repository;
    this.configuration = configuration;
    this.merger = merger;
  }

  @Override
  public Schema resolve(AnnotatedType type, ModelConverterContext context, Iterator<ModelConverter> chain) {
    Schema schema = chain.hasNext() ? chain.next().resolve(type, context, chain) : null;
    if (schema == null) {
      return null;
    }
    String fqn = typeFqn(type);
    if (fqn == null) {
      return schema;
    }
    cn.labzen.web.doc.metadata.SchemaDoc schemaDoc = repository.getSchema(fqn);
    if (schemaDoc == null) {
      return schema;
    }
    return merger.mergeSchema(schema, schemaDoc, configuration.getMergePolicy());
  }

  private static String typeFqn(AnnotatedType type) {
    Type t = type.getType();
    if (t instanceof Class<?> clazz) {
      return clazz.getName();
    }
    if (t instanceof ParameterizedType pt) {
      Type raw = pt.getRawType();
      if (raw instanceof Class<?> clazz) {
        return clazz.getName();
      }
    }
    return null;
  }

  @Override
  public int getOrder() {
    // 链首：先委派默认转换器产出完整 schema，再就地补齐描述
    return Ordered.HIGHEST_PRECEDENCE;
  }
}
