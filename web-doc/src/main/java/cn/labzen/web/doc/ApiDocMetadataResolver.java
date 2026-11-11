package cn.labzen.web.doc;

import cn.labzen.web.api.doc.ApiDocMetadata;
import cn.labzen.web.api.doc.LabzenApiDoc;
import cn.labzen.web.doc.metadata.DocMetadata;
import cn.labzen.web.doc.metadata.SchemaVersion;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 运行时解析 APT 文档元数据（T3.1）。
 * <p>
 * 入参为 Spring 注入的 Controller 实现类（即 {@code HandlerMethod.getBeanType()} 的返回类型，标准 Spring 语义下
 * {@code @LabzenApiDoc} 以 RUNTIME 保留必然可读）。流程：
 * <ol>
 *   <li>读取 {@link LabzenApiDoc} 注解，定位其 {@code value()} 指向的元数据类；</li>
 *   <li>读取元数据类的静态常量 {@code SCHEMA_VERSION}（{@code int}）做版本兼容性校验；</li>
 *   <li>读取静态常量 {@code JSON}（{@code String}），用 Jackson 反序列化为 {@link DocMetadata}；</li>
 *   <li>按 Controller 类缓存，避免重复反射与解析。</li>
 * </ol>
 * 任一环节失败时返回 {@code null}（降级为纯 SpringDoc 反射），不中断文档生成主流程。
 */
public class ApiDocMetadataResolver {

  private static final Logger log = LoggerFactory.getLogger(ApiDocMetadataResolver.class);

  private final ObjectMapper objectMapper = new ObjectMapper()
      .configure(DeserializationFeature.FAIL_ON_MISSING_CREATOR_PROPERTIES, false);
  private final Map<Class<?>, DocMetadata> cache = new ConcurrentHashMap<>();

  /**
   * 解析指定 Controller 实现类的 APT 文档元数据；无注解或解析失败时返回 {@code null}。
   *
   * @param controllerImplClass 控制器实现类（来自 {@code HandlerMethod.getBeanType()}）
   * @return 解析后的元数据，或 {@code null}
   */
  public DocMetadata resolve(Class<?> controllerImplClass) {
    if (controllerImplClass == null) {
      return null;
    }
    return cache.computeIfAbsent(controllerImplClass, this::doResolve);
  }

  /**
   * 清除缓存（用于热重载 / 测试场景）。
   */
  public void clearCache() {
    cache.clear();
  }

  private DocMetadata doResolve(Class<?> controllerImplClass) {
    LabzenApiDoc annotation = controllerImplClass.getAnnotation(LabzenApiDoc.class);
    if (annotation == null) {
      return null;
    }
    Class<?> metaClass = annotation.value();
    if (metaClass == null || !ApiDocMetadata.class.isAssignableFrom(metaClass)) {
      log.warn("Controller {} 的 @LabzenApiDoc 未指向有效的 ApiDocMetadata 实现，跳过文档合并",
          controllerImplClass.getName());
      return null;
    }

    int version = readSchemaVersion(metaClass);
    if (version < 0) {
      return null;
    }
    SchemaVersion.Compatibility compatibility = SchemaVersion.compatibility(version);
    if (compatibility == SchemaVersion.Compatibility.UNSUPPORTED) {
      log.error("APT 元数据版本 {} 高于 web-doc 支持版本 {}，拒绝合并（请升级 web-doc）：{}",
          version, SchemaVersion.CURRENT, metaClass.getName());
      return null;
    }
    if (compatibility == SchemaVersion.Compatibility.LEGACY) {
      log.warn("APT 元数据版本 {} 低于 web-doc 支持版本 {}，按旧结构解析（可能缺失新字段）：{}",
          version, SchemaVersion.CURRENT, metaClass.getName());
    }

    String json = readJson(metaClass);
    if (json == null) {
      return null;
    }
    try {
      return objectMapper.readValue(json, DocMetadata.class);
    } catch (Exception e) {
      log.error("解析 APT 文档元数据 JSON 失败：{}", metaClass.getName(), e);
      return null;
    }
  }

  private int readSchemaVersion(Class<?> metaClass) {
    try {
      return metaClass.getField("SCHEMA_VERSION").getInt(null);
    } catch (Exception e) {
      log.warn("无法读取元数据类 {} 的 SCHEMA_VERSION 常量，跳过文档合并", metaClass.getName(), e);
      return -1;
    }
  }

  private String readJson(Class<?> metaClass) {
    try {
      Object value = metaClass.getField("JSON").get(null);
      return value instanceof String s ? s : null;
    } catch (Exception e) {
      log.warn("无法读取元数据类 {} 的 JSON 常量，跳过文档合并", metaClass.getName(), e);
      return null;
    }
  }
}
