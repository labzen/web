package cn.labzen.web.doc;

import cn.labzen.web.api.doc.ApiDocMetadata;
import cn.labzen.web.api.doc.LabzenApiDoc;
import cn.labzen.web.doc.metadata.DocMetadata;
import cn.labzen.web.doc.metadata.OperationDoc;
import cn.labzen.web.doc.metadata.SchemaDoc;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.stereotype.Controller;
import org.springframework.util.ClassUtils;
import org.springframework.web.method.HandlerMethod;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * APT 文档元数据运行时索引（T3.4 接线核心）。
 * <p>
 * 按用户拍板的方式：遍历 Spring 容器中带 {@link Controller} 注解的 Bean（含 {@link org.springframework.web.bind.annotation.RestController}，
 * 因其元注解即 {@code @Controller}），从 Bean 类型（经 {@link ClassUtils#getUserClass} 剥离 CGLIB 代理）读取
 * {@link LabzenApiDoc}，经 {@link ApiDocMetadataResolver} 解析后建立两份索引：
 * <ul>
 *   <li>按 Controller 实现类 → 该 Controller 的 {@link DocMetadata}（供 {@code OperationCustomizer} 取 operation）；</li>
 *   <li>按类型全限定名 → {@link SchemaDoc}（供 {@code ModelConverter} 取模型描述）。</li>
 * </ul>
 * 扫描逻辑与 Spring 容器解耦为 {@link #buildIndex}，便于代码级测试直接喂入 Controller 类集合。
 */
public class MetadataRepository {

  private static final Logger log = LoggerFactory.getLogger(MetadataRepository.class);

  private final ApiDocMetadataResolver resolver;
  private final Map<Class<?>, DocMetadata> byController = new ConcurrentHashMap<>();
  private final Map<String, SchemaDoc> schemaByType = new ConcurrentHashMap<>();

  /**
   * 由 Spring 容器初始化：扫描所有 Controller Bean。
   */
  public MetadataRepository(ApiDocMetadataResolver resolver, ApplicationContext applicationContext) {
    this.resolver = resolver;
    List<Class<?>> classes = new ArrayList<>();
    for (String name : applicationContext.getBeanNamesForAnnotation(Controller.class)) {
      Class<?> type = applicationContext.getType(name);
      if (type != null) {
        classes.add(ClassUtils.getUserClass(type));
      }
    }
    buildIndex(classes);
  }

  /**
   * 测试友好构造：直接注入 Controller 类集合，不依赖 Spring 容器。
   */
  MetadataRepository(ApiDocMetadataResolver resolver, Collection<Class<?>> controllerClasses) {
    this.resolver = resolver;
    buildIndex(controllerClasses);
  }

  /**
   * 由 Controller 类集合建立索引（核心扫描逻辑，与容器无关）。
   */
  void buildIndex(Collection<Class<?>> controllerClasses) {
    for (Class<?> controllerClass : controllerClasses) {
      DocMetadata meta = resolver.resolve(controllerClass);
      if (meta == null) {
        continue;
      }
      byController.put(controllerClass, meta);
      for (Map.Entry<String, SchemaDoc> entry : meta.getSchemas().entrySet()) {
        SchemaDoc previous = schemaByType.putIfAbsent(entry.getKey(), entry.getValue());
        if (previous != null && !previous.equals(entry.getValue())) {
          log.warn("类型 {} 在多个 Controller 的 APT 元数据中出现且描述不一致，采用首个", entry.getKey());
        }
      }
    }
  }

  /**
   * 取某 Controller 实现类的文档元数据；无注解或未解析成功返回 {@code null}。
   */
  public DocMetadata getMetadata(Class<?> controllerImplClass) {
    return controllerImplClass == null ? null : byController.get(controllerImplClass);
  }

  /**
   * 取某模型类型（按全限定名）的 Schema 描述；未登记返回 {@code null}。
   */
  public SchemaDoc getSchema(String typeFqn) {
    return typeFqn == null ? null : schemaByType.get(typeFqn);
  }

  /**
   * 在指定 Controller 的元数据中，按方法定位对应的 operation 文档。
   * 先按方法名匹配；若存在重载（同名多 method），再用 HTTP 方法收窄。
   */
  public OperationDoc findOperation(Class<?> controllerImplClass, Method method) {
    DocMetadata meta = getMetadata(controllerImplClass);
    if (meta == null || method == null) {
      return null;
    }
    List<OperationDoc> candidates = meta.getOperations().stream()
        .filter(o -> o.getName().equals(method.getName()))
        .toList();
    if (candidates.isEmpty()) {
      return null;
    }
    if (candidates.size() == 1) {
      return candidates.get(0);
    }
    String http = StructureFingerprint.httpMethodOf(method);
    return candidates.stream()
        .filter(o -> http != null && http.equals(o.getHttpMethod()))
        .findFirst()
        .orElse(candidates.get(0));
  }

  /**
   * 便捷入口：从 {@link HandlerMethod} 取 operation 文档。
   */
  public OperationDoc findOperation(HandlerMethod handlerMethod) {
    return findOperation(handlerMethod.getBeanType(), handlerMethod.getMethod());
  }
}
