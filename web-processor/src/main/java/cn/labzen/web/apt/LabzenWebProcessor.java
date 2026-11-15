package cn.labzen.web.apt;

import cn.labzen.web.apt.config.Config;
import cn.labzen.web.apt.config.ConfigLoader;
import cn.labzen.web.apt.internal.MessagingDelegator;
import cn.labzen.web.apt.internal.context.AnnotationProcessorContext;
import cn.labzen.web.apt.internal.context.ControllerContext;
import cn.labzen.web.apt.processor.InternalProcessor;

import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.ProcessingEnvironment;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.util.ElementKindVisitor14;
import javax.tools.Diagnostic;
import java.io.Closeable;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.ServiceLoader;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import static cn.labzen.web.apt.definition.ProcessorOptions.CONFIG_DIR;
import static cn.labzen.web.apt.definition.ProcessorOptions.DUMP_SOURCE;
import static cn.labzen.web.apt.definition.TypeNames.APT_ANNOTATION_LABZEN_REST_CONTROLLER;

/**
 * Labzen Web 注解处理器。
 * <p>
 * 通过 {@code META-INF/services/javax.annotation.processing.Processor} 注册，扫描标注了
 * {@code @LabzenController} 的接口，生成 Controller 实现类、文档元数据与运行时元数据。
 * <p>
 * 生命周期约束：
 * <ul>
 *   <li>{@code init} 只保存编译环境，不访问 Filer、Elements 或 Types；</li>
 *   <li>上下文在首个处理轮次建立，最后一轮结束时释放，进程内编译复用线程时不会残留；</li>
 *   <li>跨轮只保留类型全限定名，元素在对应轮次重新解析；</li>
 *   <li>不声明已处理任何注解，保证 Lombok 等修改 AST 的处理器完整执行。</li>
 * </ul>
 */
@SupportedAnnotationTypes(APT_ANNOTATION_LABZEN_REST_CONTROLLER)
public class LabzenWebProcessor extends AbstractProcessor implements Closeable {

  private static final Comparator<InternalProcessor> PROCESSOR_COMPARATOR = Comparator.comparing(InternalProcessor::priority);

  // 静态访问点，生命周期由 ensureContext / finish 限定在单次编译内
  private static final ThreadLocal<AnnotationProcessorContext> CONTEXT_HOLDER = new ThreadLocal<>();
  private final Set<String> processedControllers = ConcurrentHashMap.newKeySet();
  private final Set<DeferredController> deferredControllers = ConcurrentHashMap.newKeySet();
  private volatile List<InternalProcessor> cachedProcessors;

  /**
   * 获取当前编译线程的注解处理器上下文
   *
   * @return 当前线程的注解处理器上下文
   */
  public static AnnotationProcessorContext getContext() {
    return CONTEXT_HOLDER.get();
  }

  @Override
  public synchronized void init(ProcessingEnvironment processingEnv) {
    super.init(processingEnv);
    resetState();
  }

  /**
   * 编译会话结束时释放状态
   * <p>
   * 编译在出现错误等情况下可能不会走到最后一轮，此时唯一可靠的收尾钩子是 {@link Closeable#close()}：
   * javac 在收尾时会对实现了 {@code Closeable} 的处理器调用该方法。
   * 不在此处释放会让状态延续到下一轮编译，出现"上一轮控制器仍未完成"的误报。
   */
  @Override
  public synchronized void close() {
    resetState();
  }

  @Override
  public Set<String> getSupportedOptions() {
    return Set.of(CONFIG_DIR, DUMP_SOURCE);
  }

  @Override
  public SourceVersion getSupportedSourceVersion() {
    return SourceVersion.latestSupported();
  }

  /**
   * 处理注解的主入口
   * <p>
   * 处理顺序：重试上一轮延迟的控制器 → 处理当前轮次发现的控制器 → 最后一轮报告失败并释放状态。
   * 返回 {@code false}，不声明已处理任何注解。
   *
   * @param annotations 被注解的类型元素集合
   * @param roundEnv    当前编译轮次的环境
   * @return false
   */
  @Override
  public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
    ensureContext(roundEnv);
    if (roundEnv.processingOver()) {
      finish();
      return false;
    }

    List<ControllerContext> deferredControllerContexts = getAndResetDeferredControllers();
    deferredControllerContexts.forEach(this::processEachController);

    List<ControllerContext> controllerContexts = getControllers(annotations, roundEnv);
    controllerContexts.forEach(this::processEachController);
    return false;
  }

  /**
   * 编译收尾：报告无法实现的控制器，并释放本次编译累积的全部状态
   */
  private void finish() {
    if (!deferredControllers.isEmpty()) {
      outputFailedControllers();
    }
    resetState();
  }

  /**
   * 清空本次编译累积的状态
   * <p>
   * 控制器集合与内部处理器实例都可能跨会话被复用，未清空会把上一轮的结果带到下一轮。
   */
  private void resetState() {
    processedControllers.clear();
    deferredControllers.clear();
    List<InternalProcessor> processors = cachedProcessors;
    if (processors != null) {
      processors.forEach(InternalProcessor::reset);
      cachedProcessors = null;
    }
    CONTEXT_HOLDER.remove();
  }

  /**
   * 建立仅属于当前编译环境的上下文
   * <p>
   * 编译环境变化时重建，进程内编译复用线程时不会沿用上一次的 Elements / Types / Filer。
   */
  private void ensureContext(RoundEnvironment roundEnv) {
    AnnotationProcessorContext current = CONTEXT_HOLDER.get();
    if (current != null && current.processingEnv() == processingEnv) {
      return;
    }

    Config config = ConfigLoader.load(processingEnv, roundEnv);
    AnnotationProcessorContext context = new AnnotationProcessorContext(processingEnv.getElementUtils(),
        processingEnv.getTypeUtils(),
        new MessagingDelegator(processingEnv.getMessager()),
        processingEnv.getFiler(),
        config,
        processingEnv);
    CONTEXT_HOLDER.set(context);
  }

  /**
   * 输出编译结束时仍未成功处理的控制器
   * <p>
   * 以 WARNING 报告并跳过：处理器属于代码生成环节，报告 ERROR 会让使用者本次编译整体失败，
   * 目标目录只写出一部分类文件；随后 IDE 的增量构建把该模块视为已构建，残缺产物会一直保留，
   * 表现为下游模块持续报"找不到某个类的类文件"。
   */
  private void outputFailedControllers() {
    deferredControllers.forEach(deferred -> getContext().messaging()
        .warning("LabzenWebProcessor: 无法实现 Controller " + deferred.qualifiedName() + "，已跳过"));
  }

  /**
   * 获取并重置上一轮延迟的控制器上下文列表
   * <p>
   * 只重试尚未耗尽重试次数的控制器，元素在当前轮次重新解析；
   * 暂时解析不到的控制器保留在队列中等待下一轮。
   *
   * @return 延迟控制器的上下文列表
   */
  private List<ControllerContext> getAndResetDeferredControllers() {
    List<ControllerContext> result = new ArrayList<>();
    Set<DeferredController> resolved = new HashSet<>();
    for (DeferredController deferred : deferredControllers) {
      if (!deferred.canRetry()) {
        continue;
      }
      TypeElement element = resolveController(deferred.qualifiedName());
      if (element != null) {
        result.add(new ControllerContext(element));
        resolved.add(deferred);
      }
    }
    deferredControllers.removeAll(resolved);
    return result;
  }

  /**
   * 在当前轮次重新解析控制器类型元素
   */
  private TypeElement resolveController(String qualifiedName) {
    return getContext().elements().getTypeElement(qualifiedName);
  }

  /**
   * 从注解和环境获取所有需要处理的控制器接口
   *
   * @param annotations 注解类型元素集合
   * @param roundEnv    编译轮次环境
   * @return 控制器上下文列表
   */
  private List<ControllerContext> getControllers(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
    return annotations.stream()
                      .filter(annotation -> annotation.getKind() == ElementKind.ANNOTATION_TYPE)
                      .flatMap(annotation -> roundEnv.getElementsAnnotatedWith(annotation)
                                                     .stream()
                                                     .map(this::asTypeElement)
                                                     .filter(Objects::nonNull)
                                                     .map(ControllerContext::new))
                      .toList();
  }

  /**
   * 处理单个控制器的完整流程
   * <p>
   * 依次执行所有处理器，最后输出成功或失败日志。
   * 如果处理过程中发生异常，会将控制器添加到延迟列表中。
   *
   * @param context 控制器上下文
   */
  private void processEachController(ControllerContext context) {
    TypeElement source = context.getSource();
    String qualifiedName = source.getQualifiedName().toString();
    if (processedControllers.contains(qualifiedName)) {
      return;
    }

    List<InternalProcessor> processors = getProcessors();
    try {
      for (InternalProcessor processor : processors) {
        processor.process(context);
      }

      processedControllers.add(qualifiedName);
      getContext().messaging()
                  .info("Labzen web processor -     process success controller: " + qualifiedName);
    } catch (Throwable e) {
      // 延迟处理：以 WARNING 记录并进入重试队列，重试耗尽后在 outputFailedControllers 中报告 ERROR。
      // ECJ 遇到 ERROR 会进入 "proceed on error" 模式，生成 Unresolved compilation problem 占位字节码。
      DeferredController existing = findDeferredController(qualifiedName);
      DeferredController deferred = existing !=
                                    null ? existing.incrementRetry() : new DeferredController(qualifiedName);
      if (existing != null) {
        deferredControllers.remove(existing);
      }
      deferredControllers.add(deferred);
      handleUncaughtError(source, e);
      getContext().messaging()
                  .info("Labzen web processor -     process failed controller: " + qualifiedName);
    }
  }

  /**
   * 在延迟队列中查找指定的控制器
   */
  private DeferredController findDeferredController(String qualifiedName) {
    return deferredControllers.stream()
                              .filter(dc -> dc.qualifiedName().equals(qualifiedName))
                              .findFirst()
                              .orElse(null);
  }

  /**
   * 处理未捕获的异常，将其转换为编译信息输出
   * <p>
   * 统一使用 WARNING 级别：处理器不能因为自身生成失败而中断使用者的编译，
   * 中断会让目标目录留下残缺产物，后续构建持续报类文件缺失。
   *
   * @param element 出错的元素
   * @param e       异常对象
   */
  private void handleUncaughtError(Element element, Throwable e) {
    StringWriter sw = new StringWriter();
    e.printStackTrace(new PrintWriter(sw));

    String reportableStacktrace = sw.toString().replace(System.lineSeparator(), "  ");
    String message = "Labzen web processor - Internal error in the mapping processor: " + reportableStacktrace;
    getContext().messaging().delegate().printMessage(Diagnostic.Kind.WARNING, message, element);
  }

  /**
   * 通过 SPI 加载所有内部处理器，并按优先级排序
   * <p>
   * 结果缓存在实例字段中，避免每次处理 Controller 时重复调用 ServiceLoader。
   *
   * @return 已排序的处理器列表
   */
  private List<InternalProcessor> getProcessors() {
    if (cachedProcessors == null) {
      synchronized (this) {
        if (cachedProcessors == null) {
          ClassLoader classLoader = this.getClass().getClassLoader();
          cachedProcessors = ServiceLoader.load(InternalProcessor.class, classLoader)
                                          .stream()
                                          .map(ServiceLoader.Provider::get)
                                          .sorted(PROCESSOR_COMPARATOR)
                                          .toList();
        }
      }
    }
    return cachedProcessors;
  }

  /**
   * 将 Element 转换为 TypeElement
   * <p>
   * 使用 Visitor 模式分别处理类和接口类型的元素。
   *
   * @param element 要转换的元素
   * @return 转换后的类型元素
   */
  private TypeElement asTypeElement(Element element) {
    return element.accept(new ElementKindVisitor14<TypeElement, Void>() {
      @Override
      public TypeElement visitTypeAsClass(TypeElement e, Void unused) {
        return e;
      }

      @Override
      public TypeElement visitTypeAsInterface(TypeElement e, Void unused) {
        return e;
      }
    }, null);
  }
}
