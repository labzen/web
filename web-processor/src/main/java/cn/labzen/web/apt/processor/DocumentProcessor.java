package cn.labzen.web.apt.processor;

import cn.labzen.web.apt.internal.MessagingDelegator;
import cn.labzen.web.apt.internal.context.AnnotationProcessorContext;
import cn.labzen.web.apt.internal.context.ControllerContext;
import cn.labzen.web.apt.internal.element.ElementClass;
import cn.labzen.web.apt.internal.doc.ControllerDoc;
import cn.labzen.web.apt.internal.doc.DocJsonWriter;
import cn.labzen.web.apt.internal.doc.FieldDoc;
import cn.labzen.web.apt.internal.doc.JavadocExtractor;
import cn.labzen.web.apt.internal.doc.OperationDoc;
import cn.labzen.web.apt.internal.doc.SchemaDoc;
import cn.labzen.web.apt.internal.doc.SourceTypeReader;
import cn.labzen.web.apt.internal.doc.StandardOperations;
import cn.labzen.web.apt.internal.doc.TypeClosureResolver;
import cn.labzen.web.apt.internal.element.ElementAnnotation;
import cn.labzen.web.apt.internal.element.ElementMethod;
import cn.labzen.web.apt.internal.element.ElementParameter;
import com.squareup.javapoet.ClassName;
import com.squareup.javapoet.CodeBlock;
import com.squareup.javapoet.FieldSpec;
import com.squareup.javapoet.JavaFile;
import com.squareup.javapoet.TypeSpec;

import javax.annotation.processing.Filer;
import javax.annotation.processing.FilerException;
import javax.lang.model.element.AnnotationMirror;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.tools.JavaFileObject;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.ArrayDeque;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

import javax.lang.model.util.Types;

/**
 * 文档生成阶段（优先级 6，位于 EVALUATE_METHODS 之后、CREATIVE 之前）。
 * <p>
 * 对每个 Controller：抽取源码 Javadoc（中文描述）、收集方法返回 / 入参类型并解析类型可达闭包，
 * 生成 {@code <Name>ControllerDoc} 元数据类（实现 {@code ApiDocMetadata}，内嵌 JSON 常量），
 * 并向生成的 Impl 类的 {@code ElementClass} 注解集合中追加 {@code @LabzenApiDoc(<Name>ControllerDoc.class)}，
 * 供运行时 web-doc 模块定位并合并进 OpenAPI。
 * <p>
 * 异常隔离：单 Controller 文档生成失败仅以 WARNING 记录，不影响其余 Controller 与 APT 主流程。
 */
public final class DocumentProcessor implements InternalProcessor {

  private static final String META_SUFFIX = "ControllerDoc";
  /**
   * 已生成文档元数据类的全限定名，避免同一编译会话内重复创建同名源文件
   */
  private final Set<String> generatedMetaTypes = new HashSet<>();
  private static final ClassName API_DOC_METADATA =
      ClassName.get("cn.labzen.web.api.doc", "ApiDocMetadata");
  private static final ClassName LABZEN_API_DOC =
      ClassName.get("cn.labzen.web.api.doc", "LabzenApiDoc");

  @Override
  public int priority() {
    return 6;
  }

  @Override
  public void reset() {
    generatedMetaTypes.clear();
  }

  @Override
  public void process(ControllerContext context) {
    if (!context.getApc().config().docEnabled()) {
      return;
    }
    AnnotationProcessorContext apc = context.getApc();
    MessagingDelegator messaging = apc.messaging();
    TypeElement source = context.getSource();
    ElementClass root = context.getRoot();
    try {
      JavadocExtractor docExtractor = JavadocExtractor.create(apc.processingEnv());
      TypeClosureResolver closureResolver =
          new TypeClosureResolver(apc.elements(), apc.types(), SourceTypeReader.create(apc.processingEnv()));

      String controllerDescription = docExtractor.extract(source);

      boolean standardEligible = sourceExtendsTemplate(apc.types(), source);

      List<OperationDoc> operations = new ArrayList<>();
      List<com.squareup.javapoet.TypeName> rootTypes = new ArrayList<>();

      for (ElementMethod method : root.getMethods()) {
        ExecutableElement methodElement = findMethodElement(source, method.getName());
        operations.add(toOperationDoc(method, methodElement, docExtractor, rootTypes, standardEligible));
      }

      List<TypeElement> schemaTypes = closureResolver.resolve(rootTypes);
      Map<String, SchemaDoc> schemas = new LinkedHashMap<>();
      for (TypeElement te : schemaTypes) {
        String typeName = te.getQualifiedName().toString();
        List<FieldDoc> fields = closureResolver.collectFields(te, docExtractor);
        schemas.put(typeName, new SchemaDoc(typeName, docExtractor.extract(te), fields,
            closureResolver.collectEnumValues(te, docExtractor)));
      }

      String fingerprint = computeFingerprint(schemas);
      ControllerDoc doc = new ControllerDoc(1, source.getSimpleName().toString(),
          controllerDescription, operations, schemas, fingerprint);

      String json = DocJsonWriter.toJson(doc);
      String metaName = metaNameOf(source.getSimpleName().toString());
      generateMetadataClass(apc.filer(), root, source, json, metaName);
      addAnnotation(root, root.getPkg(), metaName);
    } catch (Throwable t) {
      StringWriter stacktrace = new StringWriter();
      t.printStackTrace(new PrintWriter(stacktrace));
      messaging.warning("文档元数据生成失败（Controller=" + (source == null ? "?" : source.getSimpleName())
          + "），已跳过：" + stacktrace.toString().replace(System.lineSeparator(), "  "));
    }
  }

  private OperationDoc toOperationDoc(ElementMethod method, ExecutableElement methodElement,
                                     JavadocExtractor docExtractor,
                                     List<com.squareup.javapoet.TypeName> rootTypes,
                                     boolean standardEligible) {
    String name = method.getName();
    boolean isStandard = standardEligible && StandardOperations.contains(name);
    String developerDoc = methodElement == null ? "" : docExtractor.extract(methodElement);
    Map<String, String> developerParamDocs =
        methodElement == null ? Collections.emptyMap() : docExtractor.extractParameters(methodElement);

    String summary;
    String description;
    String httpMethod;
    Map<String, String> paramDocs;
    if (methodElement != null && isNotBlank(developerDoc)) {
      // 开发者在定义接口中重声明并写注释 → 注释首句作为标题，全文作为说明，@param 作为参数说明
      summary = summaryOf(developerDoc);
      description = developerDoc;
      httpMethod = httpMethodOf(methodElement);
      paramDocs = developerParamDocs;
    } else if (isStandard) {
      // 继承自标准模板且未显式注释 → 使用目录中的专业文档
      summary = StandardOperations.summaryOf(name);
      description = StandardOperations.descriptionOf(name);
      httpMethod = StandardOperations.httpMethodOf(name);
      paramDocs = StandardOperations.paramDocsOf(name);
    } else {
      summary = "";
      description = developerDoc;
      httpMethod = methodElement == null ? "" : httpMethodOf(methodElement);
      paramDocs = developerParamDocs;
    }

    rootTypes.add(method.getReturnType());
    List<FieldDoc> parameters = new ArrayList<>();
    for (ElementParameter param : method.getParameters()) {
      rootTypes.add(param.getType());
      String pd = paramDocs.getOrDefault(param.getName(), "");
      parameters.add(new FieldDoc(param.getName(), param.getType().toString(), pd, null));
    }
    return new OperationDoc(name, summary, description, httpMethod,
        method.getReturnType().toString(), parameters);
  }

  /**
   * 取注释首句作为接口标题：中英文句末标点断句，无标点时取全文，超长时截断
   */
  static String summaryOf(String doc) {
    String text = doc.trim();
    int end = text.length();
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      boolean chineseStop = c == '。' || c == '；' || c == '！' || c == '？';
      boolean englishStop = (c == '!' || c == '?')
          || (c == '.' && (i + 1 == text.length() || Character.isWhitespace(text.charAt(i + 1))));
      if (chineseStop || englishStop) {
        end = i + 1;
        break;
      }
    }
    String summary = text.substring(0, end).trim();
    return summary.length() > 80 ? summary.substring(0, 80) + "…" : summary;
  }

  /**
   * 判定 {@code source} 的接口层级是否继承了标准控制器模板（{@code StandardController} / {@code FileController}）。
   * 仅当继承标准模板时，其未显式声明的同名方法才视为标准方法，避免误伤开发者自定义的同名方法。
   */
  private boolean sourceExtendsTemplate(Types types, TypeElement source) {
    Deque<TypeElement> queue = new ArrayDeque<>();
    queue.add(source);
    Set<String> visited = new HashSet<>();
    while (!queue.isEmpty()) {
      TypeElement cur = queue.poll();
      if (cur == null || !visited.add(cur.getQualifiedName().toString())) {
        continue;
      }
      for (javax.lang.model.type.TypeMirror iface : cur.getInterfaces()) {
        Element el = types.asElement(iface);
        if (el instanceof TypeElement te) {
          if (StandardOperations.isTemplateType(te.getQualifiedName().toString())) {
            return true;
          }
          queue.add(te);
        }
      }
    }
    return false;
  }

  private static boolean isNotBlank(String s) {
    return s != null && !s.isBlank();
  }

  private ExecutableElement findMethodElement(TypeElement source, String methodName) {
    for (Element enclosed : source.getEnclosedElements()) {
      if (enclosed.getKind() == ElementKind.METHOD
          && enclosed.getSimpleName().contentEquals(methodName)) {
        return (ExecutableElement) enclosed;
      }
    }
    return null;
  }

  private String httpMethodOf(ExecutableElement methodElement) {
    for (AnnotationMirror am : methodElement.getAnnotationMirrors()) {
      Element anno = am.getAnnotationType().asElement();
      if (!(anno instanceof TypeElement te)) {
        continue;
      }
      String qualified = te.getQualifiedName().toString();
      if (qualified.startsWith("org.springframework.web.bind.annotation")) {
        switch (te.getSimpleName().toString()) {
          case "GetMapping": return "GET";
          case "PostMapping": return "POST";
          case "PutMapping": return "PUT";
          case "DeleteMapping": return "DELETE";
          case "PatchMapping": return "PATCH";
          case "RequestMapping": return "GET";
          default: break;
        }
      }
    }
    return "";
  }

  private String computeFingerprint(Map<String, SchemaDoc> schemas) {
    TreeSet<String> signature = new TreeSet<>();
    for (Map.Entry<String, SchemaDoc> entry : schemas.entrySet()) {
      StringBuilder sb = new StringBuilder(entry.getKey());
      List<String> fieldNames = new ArrayList<>();
      for (FieldDoc f : entry.getValue().fields()) {
        fieldNames.add(f.name());
      }
      fieldNames.sort(Comparator.naturalOrder());
      sb.append('(').append(String.join(",", fieldNames)).append(')');
      signature.add(sb.toString());
    }
    try {
      MessageDigest md = MessageDigest.getInstance("MD5");
      byte[] digest = md.digest(String.join("|", signature).getBytes(StandardCharsets.UTF_8));
      StringBuilder hex = new StringBuilder();
      for (byte b : digest) {
        hex.append(String.format("%02x", b));
      }
      return hex.toString();
    } catch (Exception e) {
      return "0";
    }
  }

  private static String metaNameOf(String simpleName) {
    String baseName = simpleName.endsWith("Controller")
        ? simpleName.substring(0, simpleName.length() - "Controller".length())
        : simpleName;
    return baseName + META_SUFFIX;
  }

  private void generateMetadataClass(Filer filer, ElementClass root, TypeElement source, String json, String metaName)
      throws Exception {
    String pkg = root.getPkg();
    String qualifiedName = pkg + "." + metaName;
    if (!generatedMetaTypes.add(qualifiedName)) {
      return;
    }
    List<String> chunks = DocJsonWriter.chunkRawJson(json, DocJsonWriter.MAX_CHUNK_BYTES);

    CodeBlock.Builder jsonInit = CodeBlock.builder();
    for (int i = 0; i < chunks.size(); i++) {
      if (i > 0) {
        jsonInit.add(" + ");
      }
      jsonInit.add("$S", chunks.get(i));
    }

    TypeSpec metadataClass = TypeSpec.classBuilder(metaName)
        .addModifiers(Modifier.PUBLIC, Modifier.FINAL)
        .addSuperinterface(API_DOC_METADATA)
        .addField(FieldSpec.builder(int.class, "SCHEMA_VERSION")
            .addModifiers(Modifier.PUBLIC, Modifier.STATIC, Modifier.FINAL)
            .initializer("$L", 1)
            .build())
        .addField(FieldSpec.builder(String.class, "JSON")
            .addModifiers(Modifier.PUBLIC, Modifier.STATIC, Modifier.FINAL)
            .initializer(jsonInit.build())
            .build())
        .build();

    JavaFile javaFile = JavaFile.builder(pkg, metadataClass).build();
    JavaFileObject fileObject;
    try {
      fileObject = filer.createSourceFile(qualifiedName, source);
    } catch (FilerException e) {
      // 该类型已存在于本次编译或编译输出中，沿用已有产物
      return;
    }
    try (Writer writer = fileObject.openWriter()) {
      writer.write(javaFile.toString());
    }
  }

  private void addAnnotation(ElementClass root, String pkg, String metaName) {
    ElementAnnotation annotation = new ElementAnnotation(LABZEN_API_DOC,
        java.util.Map.of("value", ClassName.get(pkg, metaName)));
    root.getAnnotations().add(annotation);
  }
}
