package cn.labzen.web.doc;

import cn.labzen.web.doc.metadata.DocMetadata;
import cn.labzen.web.doc.metadata.OperationDoc;

import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.lang.annotation.Annotation;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;

/**
 * 运行时结构指纹（T3.2）：用于检测「Controller 实际结构与 APT 文档元数据是否一致」。
 * <p>
 * 典型场景：开发者改了接口（增删方法、改参数/返回类型）却未用 APT 重新编译，导致元数据与运行时不匹配。
 * 指纹分别由「运行时反射 Controller 的请求映射方法签名」与「APT 元数据中的 operations」计算得到，
 * 两者比对：一致则认为元数据可信；不一致则交由 {@link MismatchPolicyResolver} 按 {@code mismatch-policy} 裁决。
 * <p>
 * 指纹内容（规范化、排序后拼接）：每个接口方法 = {@code 方法名|HTTP方法|参数类型列表|返回类型}。
 */
public final class StructureFingerprint {

  private StructureFingerprint() {
  }

  /**
   * 由运行时 Controller 实现类反射请求映射方法，计算结构指纹。
   *
   * @param controllerImplClass 控制器实现类（来自 {@code HandlerMethod.getBeanType()}）
   * @return 规范化指纹字符串；无映射方法时返回空串
   */
  public static String fromController(Class<?> controllerImplClass) {
    if (controllerImplClass == null) {
      return "";
    }
    TreeSet<String> sigs = new TreeSet<>();
    for (Method method : controllerImplClass.getMethods()) {
      String http = httpMethodOf(method);
      if (http == null) {
        continue;
      }
      String params = String.join(",", Arrays.stream(method.getParameterTypes())
          .map(Class::getName)
          .toList());
      sigs.add(method.getName() + "|" + http + "|" + params + "|" + method.getReturnType().getName());
    }
    return String.join(";", sigs);
  }

  /**
   * 由 APT 文档元数据中的 operations 计算结构指纹（与 {@link #fromController} 同构，便于直接比对）。
   *
   * @param metadata 解析后的 APT 元数据
   * @return 规范化指纹字符串；无 operations 时返回空串
   */
  public static String fromMetadata(DocMetadata metadata) {
    if (metadata == null || metadata.getOperations() == null) {
      return "";
    }
    TreeSet<String> sigs = new TreeSet<>();
    for (OperationDoc op : metadata.getOperations()) {
      String params = op.getParameters() == null ? ""
          : String.join(",", op.getParameters().stream().map(f -> f.getType()).toList());
      sigs.add(op.getName() + "|" + (op.getHttpMethod() == null ? "" : op.getHttpMethod()) + "|"
          + params + "|" + (op.getReturnType() == null ? "" : op.getReturnType()));
    }
    return String.join(";", sigs);
  }

  /**
   * 比对运行时结构与 APT 元数据是否一致（指纹相等即一致）。任一侧为空时视为不可判定，返回 {@code true} 以避免误判。
   *
   * @param metadata            APT 元数据
   * @param controllerImplClass 运行时 Controller 实现类
   * @return 是否一致
   */
  public static boolean matches(DocMetadata metadata, Class<?> controllerImplClass) {
    String a = fromMetadata(metadata);
    String b = fromController(controllerImplClass);
    if (a.isEmpty() || b.isEmpty()) {
      return true;
    }
    return a.equals(b);
  }

  public static String httpMethodOf(Method method) {
    List<String> methods = new ArrayList<>();
    collectHttp(AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class), methods);
    if (methods.isEmpty() && AnnotatedElementUtils.findMergedAnnotation(method, GetMapping.class) != null) {
      methods.add("GET");
    }
    if (methods.isEmpty() && AnnotatedElementUtils.findMergedAnnotation(method, PostMapping.class) != null) {
      methods.add("POST");
    }
    if (methods.isEmpty() && AnnotatedElementUtils.findMergedAnnotation(method, PutMapping.class) != null) {
      methods.add("PUT");
    }
    if (methods.isEmpty() && AnnotatedElementUtils.findMergedAnnotation(method, DeleteMapping.class) != null) {
      methods.add("DELETE");
    }
    if (methods.isEmpty() && AnnotatedElementUtils.findMergedAnnotation(method, PatchMapping.class) != null) {
      methods.add("PATCH");
    }
    if (methods.isEmpty()) {
      return null;
    }
    return String.join("+", methods);
  }

  private static void collectHttp(RequestMapping requestMapping, List<String> methods) {
    if (requestMapping == null) {
      return;
    }
    for (RequestMethod rm : requestMapping.method()) {
      methods.add(rm.name());
    }
  }
}
