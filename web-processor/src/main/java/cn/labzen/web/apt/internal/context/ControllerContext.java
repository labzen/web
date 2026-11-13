package cn.labzen.web.apt.internal.context;

import cn.labzen.web.apt.LabzenWebProcessor;
import cn.labzen.web.apt.evaluate.annotation.MethodAnnotationErasableEvaluator;
import cn.labzen.web.apt.evaluate.generics.InterfaceGenericsEvaluator;
import cn.labzen.web.apt.internal.element.ElementClass;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.Setter;

import javax.lang.model.element.TypeElement;
import javax.lang.model.type.TypeMirror;
import java.util.List;

import static cn.labzen.web.apt.definition.TypeNames.INTERFACE_BASE_CONTROLLER;

@Getter
@Setter
public class ControllerContext {

  private final TypeElement source;
  @Getter(AccessLevel.NONE)
  private TypeMirror cachedAncestorControllerType;

  private List<InterfaceGenericsEvaluator> genericsEvaluators;
  private List<MethodAnnotationErasableEvaluator> annotationEvaluators;
  private ElementClass root;

  public ControllerContext(TypeElement source) {
    this.source = source;
  }

  /**
   * 基础 Controller 接口的类型，在方法求值时按需解析
   */
  public TypeMirror getAncestorControllerType() {
    if (cachedAncestorControllerType == null) {
      TypeElement base = LabzenWebProcessor.getContext().elements().getTypeElement(INTERFACE_BASE_CONTROLLER);
      cachedAncestorControllerType = base == null ? null : base.asType();
    }
    return cachedAncestorControllerType;
  }

  public AnnotationProcessorContext getApc() {
    return LabzenWebProcessor.getContext();
  }
}
