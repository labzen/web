package cn.labzen.web.apt.internal.doc;

import cn.labzen.web.apt.internal.Utils;

import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.PackageElement;
import javax.lang.model.element.RecordComponentElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import com.squareup.javapoet.TypeName;

/**
 * T2.4 类型可达闭包解析器。
 * <p>
 * 以接口方法的返回类型 / 入参类型为根，递归收集业务 DTO 与枚举（跳过 java.* / javax.* / jakarta.* 等框架类型），
 * 且对 {@code List<MenuDto>} 这类泛型容器跳过容器本身、跟随其类型参数。循环引用由 {@code visited} 收敛。
 * 返回有序的复杂类型列表，供 {@link SchemaDoc} 生成；框架内置类型仅作为类型名出现在文档中。
 */
public final class TypeClosureResolver {

  private final Elements elements;
  private final Types types;

  public TypeClosureResolver(Elements elements, Types types) {
    this.elements = elements;
    this.types = types;
  }

  /**
   * 解析根类型集合的可达闭包，返回需要生成 Schema 的复杂类型（业务 DTO / 枚举），按全限定名排序保证稳定。
   *
   * @param rootTypes 根类型（接口返回类型 / 入参类型，可能为 ClassName 或 ParameterizedTypeName 等）
   * @return 复杂类型列表（业务 DTO / 枚举），不含框架内置类型
   */
  public List<TypeElement> resolve(List<TypeName> rootTypes) {
    Set<TypeElement> visited = new LinkedHashSet<>();
    List<TypeElement> result = new ArrayList<>();
    for (TypeName root : rootTypes) {
      TypeElement te = resolveToTypeElement(root);
      collectType(te == null ? null : te.asType(), visited, result);
    }
    result.sort(Comparator.comparing(t -> t.getQualifiedName().toString()));
    return result;
  }

  private TypeElement resolveToTypeElement(TypeName typeName) {
    if (typeName instanceof com.squareup.javapoet.ClassName cn) {
      return elements.getTypeElement(cn.toString());
    }
    if (typeName instanceof com.squareup.javapoet.ParameterizedTypeName ptn) {
      return elements.getTypeElement(ptn.rawType.toString());
    }
    return null;
  }

  private void collectType(TypeMirror tm, Set<TypeElement> visited, List<TypeElement> result) {
    if (tm == null || tm.getKind().isPrimitive() || tm.getKind() == TypeKind.VOID) {
      return;
    }
    if (tm.getKind() == TypeKind.ARRAY) {
      collectType(((ArrayType) tm).getComponentType(), visited, result);
      return;
    }
    if (tm.getKind() != TypeKind.DECLARED) {
      return;
    }
    DeclaredType declared = (DeclaredType) tm;
    Element element = declared.asElement();
    if (!(element instanceof TypeElement te)) {
      return;
    }
    // 跟随泛型类型参数（如 List<MenuDto> 中的 MenuDto）
    for (TypeMirror typeArg : declared.getTypeArguments()) {
      collectType(typeArg, visited, result);
    }
    if (isFrameworkType(te)) {
      return;
    }
    if (!visited.add(te)) {
      return;
    }
    result.add(te);
    for (Element enclosed : te.getEnclosedElements()) {
      if (enclosed.getKind() == ElementKind.FIELD || enclosed.getKind() == ElementKind.ENUM_CONSTANT) {
        collectType(enclosed.asType(), visited, result);
      }
    }
    if (te.getRecordComponents() != null) {
      for (RecordComponentElement rce : te.getRecordComponents()) {
        collectType(rce.asType(), visited, result);
      }
    }
  }

  /**
   * 框架内置类型（java.* / javax.* / jakarta.*）仅作为类型名出现，不生成 Schema 字段细节。
   */
  private boolean isFrameworkType(TypeElement te) {
    PackageElement pkg = elements.getPackageOf(te);
    if (pkg == null) {
      return false;
    }
    String name = pkg.getQualifiedName().toString();
    return name.startsWith("java.") || name.startsWith("javax.") || name.startsWith("jakarta.");
  }

  /**
   * 收集某复杂类型的字段文档（声明字段 + record 组件），用于生成 {@link SchemaDoc}。
   */
  public List<FieldDoc> collectFields(TypeElement te, JavadocExtractor docExtractor) {
    List<FieldDoc> fields = new ArrayList<>();
    for (Element enclosed : te.getEnclosedElements()) {
      if (enclosed.getKind() == ElementKind.FIELD && !enclosed.getModifiers().contains(javax.lang.model.element.Modifier.STATIC)) {
        fields.add(toFieldDoc(enclosed, docExtractor));
      }
    }
    if (te.getRecordComponents() != null) {
      for (RecordComponentElement rce : te.getRecordComponents()) {
        fields.add(toFieldDoc(rce, docExtractor));
      }
    }
    return fields;
  }

  private FieldDoc toFieldDoc(Element field, JavadocExtractor docExtractor) {
    String type = Utils.getSimpleName(TypeName.get(field.asType()));
    return new FieldDoc(field.getSimpleName().toString(), type, docExtractor.extract(field));
  }
}
