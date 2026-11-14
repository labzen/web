# web-processor 与 Lombok 共存：问题剖析、库侧修复与业务方排查指引

> 用途：交付业务方项目评估，作为在业务方工程中继续剖析 IDEA 编译失败的输入材料。
> 日期：2026-11-13
> 源码基线：`labzen/web` 提交 `85bf00f`，另含 `web-processor/pom.xml` 的处理器路径配置。

## 1. 结论摘要

存在两层彼此独立的问题，任何一层被解决都不能替代另一层：

| 层级 | 现象 | 触发环境 | 当前状态 | 剖析责任侧 |
|------|------|----------|----------|------------|
| L1 | 业务方 IDEA 中编译失败，字节码出现父类信息或 Lombok 生成成员缺失 | IDEA 的进程内编译 | **未解决**，需业务方工程继续剖析 | 业务方项目 |
| L2 | 库自身 `mvn deploy` 在 `web-processor` 编译阶段失败 | Maven 干净构建 | **已修复**，`mvn clean verify` 全量通过 | 本仓库 |

本仓库没有业务方工程、没有 IDEA 编译日志与字节码样本，因此本文不对 L1 的根因下定论，只给出已确认事实、边界条件与可证伪的假设清单。

三条关键前提：

1. **库侧已消除 `web-processor` 引入的争抢因素**：processor path 只保留一个处理器、`init` 不访问 Filer、不 claim 注解、跨轮不持有 `Element`、状态在编译收尾复位。
2. **库侧改动无法直接修复 IDEA 编译**：`maven-compiler-plugin` 的配置只作用于 Maven 发起的编译；IDEA 默认使用自己的 JPS 编译器与自己的注解处理器发现机制。
3. **1.3.1 的 deploy 曾失败**，仓库中可能尚无该版本产物。业务方若仍解析到 1.3.0，本文所述库侧改动全部不生效。这是排查的第一步。

## 2. 第一轮排查：库侧已确认的争抢点

### 2.1 现象

使用 web-processor 的项目在 IDEA 中 `Build → Build Project` 或使用 ECJ 编译时，编译过程不报错，但产物中的类方法体可能包含：

```java
throw new Error("Unresolved compilation problem: \n\t... cannot be resolved\n");
```

该现象在 `.archives/compiler-requirement-javac.md` 中有完整记录，其特征是"编译无错误、字节码被占位实现污染"，并会沿依赖链级联。所谓 `super_class` 丢失属于这类占位字节码或符号未完成的表现，不是 javac 把类文件的 `super_class` 字段写错。

### 2.2 已确认的问题点

下表记录排查阶段定位到的问题点，属于对现象的解释；库侧当前实现见第 3 节。

| 编号 | 证据位置 | 问题 | 对业务方编译的影响 |
|------|----------|------|--------------------|
| P0-1 | `web-processor/pom.xml` 的 `auto-service` 依赖 | 该 jar 内含 `META-INF/services/javax.annotation.processing.Processor`（`AutoServiceProcessor`），且为 compile 作用域 | 业务方 processor path 上多出一个处理器，改变发现链路与执行顺序 |
| P0-2 | `config/ConfigLoader.java` 的模块目录探测 | `init()` 阶段调用 `Filer.createResource(CLASS_OUTPUT, "", "___probe___")` | JSR-269 规定 Filer 在处理轮次内使用；此处是编译链路中最早的抢跑点，污染 `JavacFiler` 的轮次记账 |
| P0-3 | `web-parent/pom.xml` 的 Lombok 声明 | 无 `scope` / `optional` | 存在向业务方传递 Lombok 的依赖路径 |
| P1-1 | `internal/context/ControllerContext.java`、`processor/EvaluateMethodsProcessor.java`、`processor/DocumentProcessor.java`、`internal/doc/TypeClosureResolver.java` | 第一轮 `process()` 内大量 `getTypeElement().asType()`、`directSupertypes`、`asMemberOf`、`isAssignable`、`getEnclosedElements`、`DocTrees.getPath`；文档生成默认开启 | 对业务源码元素强制完成 `ClassSymbol` 与 attribution；若发生在 Lombok 完成 AST 变换之前，符号会被冻结 |
| P1-2 | `LabzenWebProcessor.java`、`DeferredController.java`、`internal/element/ElementClass.java` | 跨轮持有 `TypeElement` / `TypeMirror`；静态 `ThreadLocal<AnnotationProcessorContext>` 无 `remove()`；带状态的 `InternalProcessor` 实例被缓存 | 增量编译复用处理器实例或编译线程时，符号与状态跨编译串扰 |
| P1-3 | `LabzenWebProcessor.process()` | 无条件 `return true`，含 `processingOver()` 轮 | 声明已处理注解，属规范瑕疵 |
| P2 | `LabzenWebProcessor.java`、`processor/DocumentProcessor.java` | 固定 `@SupportedSourceVersion(RELEASE_21)`、未声明 `-A` 选项、最后一轮 `getTypeElement` 无空值检查、文档阶段异常仅输出 `t.getMessage()` | 诊断信息不足，掩盖现场 |
| P3 | `.archives/compiler-requirement-javac.md` | 生成的 ControllerImpl 委托 Service 层，参数 DTO/Entity 依赖 Lombok 增强，并可继续继承基类 | 生成代码的间接依赖链比一般 APT 深，同轮编译时依赖类型可能尚未就绪 |

### 2.3 已排除的因素

- `@SupportedAnnotationTypes` 只声明 `cn.labzen.web.api.annotation.LabzenController`，claim 集中不包含 Lombok 注解。
- main 源码未使用 `com.sun.tools.javac.*`、反射、自定义 ClassLoader；`DocTrees` 属于 JDK 公开的 Tree API。
- `byte-buddy` / `objenesis` 在注解处理执行期零引用，ByteBuddy 只在 `web-core` 运行时生成分页代理。
- `lombok-mapstruct-binding` 解决的正是 processor 顺序与 Lombok 产物可见性，与 L1 属同类问题；它配套的做法是 `annotationProcessorPaths` 显式排序，而非新增一个 binding 模块。

## 3. 库侧当前实现

| 范围 | 文件 | 当前实现要点 |
|------|------|--------------|
| A 依赖隔离 | `web-processor/src/main/resources/META-INF/services/javax.annotation.processing.Processor` | 标准 JSR-269 SPI 注册，内容仅 `cn.labzen.web.apt.LabzenWebProcessor`；`auto-service`、`byte-buddy`、`objenesis` 不作为依赖进入业务方；`web-parent` 中 Lombok 为 `provided + optional` |
| B 生命周期 | `LabzenWebProcessor.java` | `init()` 只保存编译环境；上下文在首个处理轮次由 `ensureContext()` 建立，`processingEnv` 变化时重建；`finish()` 报告失败控制器、清理状态并 `CONTEXT_HOLDER.remove()`；`process()` 返回 `false`；`getSupportedSourceVersion()` 返回 `latestSupported()`；`getSupportedOptions()` 声明两个 `-A` 参数 |
| B 配置加载 | `config/ConfigLoader.java` | 只做文件系统读取，不访问 Filer/Elements/Types；配置目录支持 `-Alabzen.web.config=<dir>`，未指定时从当前工作目录向上定位含 `pom.xml` 的模块根与项目根；读取失败降级为 WARNING |
| B 跨轮状态 | `DeferredController.java`、`internal/context/ControllerContext.java` | 延迟队列与已处理集合只存全限定名，元素在对应轮次重新 `getTypeElement` 解析；基础 Controller 类型按需解析 |
| B 状态复位与诊断 | `processor/InternalProcessor.java`、`EvaluateMethodsProcessor.java`、`MetadataGenerateProcessor.java`、`DocumentProcessor.java`、`internal/ClassCreator.java` | `reset()` 释放有状态内部处理器；文档阶段失败输出完整堆栈；诊断开关从 `processingEnv.getOptions()` 读取 |
| C 顺序治理 | `.archives/compiler-requirement-javac.md` | 消费方用 `annotationProcessorPaths` 声明 `lombok → lombok-mapstruct-binding → mapstruct-processor → web-processor` |
| D 文档 | `.archives/compiler-requirement-javac.md` | 显式处理器顺序为首要措施；`forceLegacyJavacApi` 为兜底并说明其代价 |
| E 回归门禁 | `src/test/java/cn/labzen/web/apt/LombokCoexistTest.java` | 三个用例：SPI 只注册一个处理器、注解/选项契约、真实 Lombok 共存编译（走 Filer 路径，反射断言 `super_class` 与 `getName`/`setName`） |
| F 构建安全 | `LabzenWebProcessor.java` | 所有失败路径只报 WARNING，不向消费者编译报 ERROR；实现 `Closeable.close()` 并在 `init` 复位，异常中断的编译不把状态带到下一轮 |
| F 生成幂等 | `ClassCreator.java`、`DocumentProcessor.java`、`MetadataGenerateProcessor.java` | `createSourceFile` / `createResource` 遇到 `FilerException`（该类型或资源已存在）时沿用既有产物，不中断该控制器 |
| F 降级 | `internal/doc/JavadocExtractor.java`、`config/ConfigLoader.java` | Tree API 不可用时注释抽取返回空串，不抛异常；输出目录探测使用非空相对名，探测失败回落到工作目录策略 |

### 3.1 编译参数

| 参数 | 作用 |
|------|------|
| `-Alabzen.web.config=<dir>` | 指定 `labzen.web.config` 所在目录 |
| `-Alabzen.web.processor.dump=true` | 把生成的源码副本写入 `target/labzen-dump/`，用于核对生成代码实际引用了哪些业务类型 |

### 3.2 构建中断的影响链

注解处理器报告 `Diagnostic.Kind.ERROR` 会中止当前编译的类文件写出：目标目录只留下中断前已写出的那部分类。IDE 的增量构建随后把该模块视为"已构建"，残缺产物长期保留，下游模块在编译或启动时持续报 `找不到 xxx 的类文件`。清理困难在于问题现象出现在下游、触发点在上游，且重新打开工程或普通 Rebuild 不一定能覆盖残缺输出。

因此处理器侧的设计约束是：生成失败、元素暂不可解析、目标文件已存在，一律降级为 WARNING 并跳过该控制器，由使用者的编译继续完成；需要清理时只需一次全量构建。

## 4. `mvn deploy` 编译错误：根因与修复

### 4.1 报错

```
[ERROR] 服务配置文件不正确, 或构造处理程序对象javax.annotation.processing.Processor:
        Provider cn.labzen.web.apt.LabzenWebProcessor not found时抛出异常错误
[ERROR] Failed to execute goal ... maven-compiler-plugin:3.15.0:compile (default-compile)
        on project web-processor: Compilation failure
```

失败位置是 `web-processor` 自身的 `default-compile`，与业务方工程无关。

### 4.2 根因链路

1. `process-resources` 把 `src/main/resources/META-INF/services/javax.annotation.processing.Processor` 复制进 `target/classes`。
2. `target/classes` 同时是本模块编译的 classpath 与编译输出目录。
3. javac 在 `compile` 阶段扫描 classpath 上的 SPI 文件。
4. javac 尝试实例化 `cn.labzen.web.apt.LabzenWebProcessor`，但该类此刻尚未编译生成。
5. 抛出 `ServiceConfigurationError`，`default-compile` 失败。

`@AutoService` 的 SPI 由注解处理器在编译轮次内部生成，javac 首次扫描 classpath 时文件尚不存在，因此不触发该自举冲突；标准 SPI 文件需要在模块自身编译期显式隔离处理器路径。

增量构建下 `target/classes` 可能残留上一次编译的 `LabzenWebProcessor.class`，使该错误不出现。**验证必须执行 `mvn clean ...`**，否则结论不可靠。

### 4.3 修复

`web-processor/pom.xml` 的 `maven-compiler-plugin` 配置 `annotationProcessorPaths`，路径中只包含 Lombok（版本从 `labzen-bom` 的 dependencyManagement 解析）：

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-compiler-plugin</artifactId>
  <configuration>
    <annotationProcessorPaths>
      <path>
        <groupId>org.projectlombok</groupId>
        <artifactId>lombok</artifactId>
      </path>
    </annotationProcessorPaths>
  </configuration>
</plugin>
```

javac 指定了 `-processorpath` 后只从该路径发现处理器，`target/classes` 中的自身 SPI 不再进入发现流程。SPI 文件仍位于 `src/main/resources`，打包后由业务方从 jar 读取。该 `build` 配置不会被依赖方继承。

### 4.4 方案取舍

| 备选 | 不采用的原因 |
|------|--------------|
| `<proc>none</proc>` | `web-processor` main 源码有 9 个文件依赖 Lombok 的 `@Getter` / `@Setter` / `@RequiredArgsConstructor`，禁用注解处理会直接编译失败 |
| 把 SPI 移出 `src/main/resources`、改在打包期复制 | IDE 直接运行测试时 classpath 不含 SPI，且额外增加 resources 插件配置 |
| 用 `-processor` 显式指定 Lombok 内部类名 | 依赖 `lombok.launch.AnnotationProcessorHider$*` 的内部命名，版本升级易失效 |

### 4.5 验证结果

| 验证项 | 结果 |
|--------|------|
| `mvn -pl web-processor -am clean test-compile` | 修复前复现同款报错，修复后通过 |
| `mvn clean verify -Dgpg.skip=true`（全量 reactor） | 通过 |
| 全部 surefire 报告 | `failures=0 errors=0`（父 pom 配了 `testFailureIgnore=true`，已逐份核对报告而非只看退出码） |
| `jar tf web-processor-1.3.1.jar` | 含 `META-INF/services/javax.annotation.processing.Processor` |
| `LombokCoexistTest` | 3 个用例通过 |

## 5. 关键边界：库侧改动为什么不直接作用于 IDEA

1. `maven-compiler-plugin` 的 `annotationProcessorPaths`、`compilerId`、`forceLegacyJavacApi` 只对 **Maven 发起的编译**生效。IDEA 默认的 JPS 编译不读取这些配置；只有开启 `Delegate IDE build/run actions to Maven` 时，IDEA 才把构建交给 Maven。
2. IDEA 的注解处理器发现由 `Settings → Build, Execution, Deployment → Compiler → Annotation Processors` 决定，默认从项目 classpath 获取处理器，与 `annotationProcessorPaths` 的声明顺序无关。
3. `forceLegacyJavacApi` 让 maven-compiler-plugin 绕开 JSR-199 `JavacTask`、改用 `com.sun.tools.javac.Main` 的进程内入口；它不作用于 IDEA JPS 自身的编译器，且 legacy 入口经 plexus 捕获诊断流，部分编译警告不会显示。
4. 生成的 ControllerImpl 会穿过 Service 层引用业务 DTO，DTO 上的 Lombok 增强产物必须在符号解析前就绪。processor 顺序与编译器选择都是必要条件，库侧单方面无法保证。
5. ECJ 与 IDEA 的增量编译在遇到编译错误时可能进入 proceed-on-error，把类方法体替换为占位实现并沿依赖链级联；这类产物的外观就是父类信息或成员缺失。

## 6. 业务方排查清单

### 6.1 前置：版本与产物（最高优先）

1. 执行 `mvn dependency:tree -Dincludes=cn.labzen:web-processor,org.projectlombok:lombok,com.google.auto.service:auto-service`，确认解析到的 `web-processor` 版本。
2. 检查本地仓库与业务方 classpath 中是否仍是 `web-processor-1.3.0.jar`：其中含 `auto-service` 传递依赖，会带来第二个 Processor。
3. 若 1.3.1 尚未发布成功，业务方项目当前不具备本文第 3 节的任何库侧修复；此时后续剖析的结论不能直接用于评价新版本。
4. 版本确认后执行 `mvn clean` 并刷新 IDEA 项目、清理 IDEA 缓存，避免旧产物干扰。

### 6.2 Maven 构建配置

- `annotationProcessorPaths` 按 `lombok → lombok-mapstruct-binding → mapstruct-processor → web-processor` 声明，版本属性按业务方实际配置替换；完整片段见 `.archives/compiler-requirement-javac.md`。
- `compilerId` 为 `javac`，保留 `<parameters>true</parameters>`（生成代码依赖方法参数名）。
- 记录 `forceLegacyJavacApi` 是否仍存在，并分别记录"保留 / 移除"两种情况下的编译表现，用于判断该参数是否在掩盖问题。

### 6.3 IDEA 设置

需要核对并留档的值：

- `Settings → Build, Execution, Deployment → Compiler → Java Compiler` → **Use compiler**（应为 `Javac`，不得为 Eclipse/ECJ）。
- `Settings → Build, Execution, Deployment → Compiler → Annotation Processors` → 是否启用注解处理、采用 "Obtain processors from project classpath" 还是显式 Processor path、Processor path 的实际内容。
- 是否开启 `Delegate IDE build/run actions to Maven`。
- IDEA 使用的 JDK 版本，以及业务方项目 SDK 与 Maven 的 JDK 是否一致。

### 6.4 Processor 冗余与顺序

- 列出实际参与编译的 processor 清单，确认是否存在 `AutoServiceProcessor`、重复 Lombok、多个 `web-processor` 版本或 `LabzenWebProcessor` 出现两次。
- 在编译输出中观察处理器 NOTE 的先后顺序，确认 Lombok 的处理发生在 `LabzenWebProcessor` 之前。
- 使用 `-Xlint:processing` 观察轮次与未被识别的 `-A` 参数。

### 6.5 编译产物验证

对出问题的类分别检查 Maven 与 IDEA 两种产物路径（`target/classes` 与 `out/production`）：

- `javap -verbose <类>` 查看 `super_class` 指向是否与源码一致。
- `javap -p <类>` 核对 Lombok 生成的 getter/setter、构造器是否齐全。
- 在 class 文件中检索 `Unresolved compilation problem` 字符串，判断是否属于 ECJ/JPS 的占位字节码。
- 对比两种产物路径下同一个类的差异，用以区分"编译器不同"还是"processor 顺序不同"。

### 6.6 诊断开关与日志

- 在业务方编译参数中加入 `-Alabzen.web.processor.dump=true`，从 `target/labzen-dump/` 取出生成的 ControllerImpl，核对它实际引用了哪些业务 DTO 及其继承链。
- 加入 `-Alabzen.web.config=<dir>` 固定配置目录，排除配置定位差异。
- 保留 IDEA Build 输出窗口的完整 NOTE / WARNING / ERROR；`web-processor` 在文档阶段失败时会输出完整堆栈，这类 WARNING 是重要线索。

## 7. 候选根因假设（可证伪）

| 编号 | 假设 | 判别方法 |
|------|------|----------|
| H1 | 业务方仍解析到 1.3.0，`mvn deploy` 未成功，库侧修复未生效 | `dependency:tree`、jar 内 SPI 与 `javap` 校验版本 |
| H2 | IDEA 走 JPS 或 ECJ，Maven 的 `annotationProcessorPaths` / `compilerId` / `forceLegacyJavacApi` 未生效 | 核对 Delegate 设置、Use compiler、`target/classes` 与 `out/production` 产物差异 |
| H3 | processor 顺序未固定，`web-processor` 先于 Lombok 完成符号解析 | Build 输出中的处理器顺序、`annotationProcessorPaths` 声明顺序 |
| H4 | processor path 存在冗余 Processor（`auto-service` 残留、重复 Lombok、多版本 `web-processor`） | 依赖树与 IDEA Processor path 清单 |
| H5 | proceed-on-error 生成占位字节码，表现为父类或成员缺失 | class 中检索 `Unresolved compilation problem`，`javap -verbose` 检查 `super_class` |
| H6 | 生成代码引用的业务 DTO 与 DTO 的 Lombok 产物处于同一编译批次，依赖尚未就绪 | 用 dump 开关查看生成源码；把该 DTO 改为预编译类或拆分模块后复测 |

H6 与 `.archives/compiler-requirement-javac.md` 记录的"ECJ 同轮编译 + 深依赖链"一致，属于库侧无法单方面消除的架构性约束。

## 8. 请业务方提供的信息

1. IDEA 版本、JDK 版本、操作系统。
2. IDEA 编译失败的完整报错与 Build 输出窗口全文（含 NOTE / WARNING）。
3. 业务方根 `pom.xml` 中 `maven-compiler-plugin` 的配置片段，含 `annotationProcessorPaths`、`compilerId`、`forceLegacyJavacApi`。
4. `mvn dependency:tree` 中 `web-processor` / Lombok / `auto-service` 相关输出。
5. 第 6.3 节列出的 IDEA 设置值，以及是否启用 Delegate build。
6. 出问题类的 `javap -verbose` 与 `javap -p` 输出，或 class 文件样本。
7. `target/classes` 与 `out/production` 下同一类的对比结果。
8. 保留与移除 `forceLegacyJavacApi` 两种情况下的编译结果。
9. 开启 `-Alabzen.web.processor.dump=true` 后生成的 ControllerImpl 源码。

## 9. 参考

- `.archives/compiler-requirement-javac.md` — 编译器要求、消费方配置、ECJ proceed-on-error 现象记录
- `web-processor/src/test/java/cn/labzen/web/apt/LombokCoexistTest.java` — Lombok 共存回归门禁
- `web-processor/src/main/java/cn/labzen/web/apt/LabzenWebProcessor.java` — 处理器当前实现
