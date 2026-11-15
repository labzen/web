# 启动期 Controller 实现方案

> 用途：业务方项目评估与实施的设计依据。
> 日期：2026-11-15
> 参考基线：提交 `5562677d^`（Kotlin 单模块时代的启动期生成方案）
> 当前代码基线：提交 `2807e40`
> 状态：设计已固化，不含代码改动。

---

## 1. 背景与决策记录

### 1.1 背景

业务方项目在修改几次代码后，IDEA 下增量编译或 Rebuild 会失败，怀疑与 `web-processor` 的 APT 和 Lombok 之间的轮次争抢有关，真凶尚未完全定位。库侧已完成一轮 APT 规范化（标准 SPI 注册、`init` 不碰 Filer、不 claim 注解、跨轮不持有 `Element`、显式 `annotationProcessorPaths` 顺序），IDEA 编译仍未通过。相关事实与排查清单见 `.archives/apt-lombok-idea-compilation-assessment.md`。

本方案的技术判断：**Controller 实现物在应用启动期产生，业务方编译期不参与该过程**。`web-processor` 不进入业务方的 javac 编译，Lombok 与 `web-processor` 的争抢链路在业务方工程中消失；业务方 IDEA 的增量编译链路上只剩 Lombok 及其自身处理器。

这不等于定位了 IDEA 失败的真凶，而是移除本库引入的可疑变量。

### 1.2 决策总表

| # | 决策 |
|---|---|
| 1 | **发现机制**：扫描 `@LabzenRestController` 注解；标注该注解的业务 Controller 接口**必须继承**某个 `LabzenController` 子接口 |
| 2 | **端点集合**：完全由继承链决定。不允许凭空生成端点，两种实现模式都只处理接口已声明的方法 |
| 3 | **类型来源**：`StandardController<BS, RB, ID>` / `SimplestController<BS>` / `FileController<RB>` 的泛型实参；注解不承载类型 |
| 4 | 不同父接口的泛型实参之间**不做一致性校验**（例如 `StandardController` 的 `RB` 与 `FileController` 的 `RB` 允许是不同类型） |
| 5 | `@LabzenController`（注解）更名为 `@LabzenRestController`，作为 `@RestController` 的组合注解，`RetentionPolicy.RUNTIME`，可选属性仅 `serviceBeanName` |
| 6 | `cn.labzen.web.api.controller.LabzenController`（空标记接口）保留，继续作为标准接口族的根 |
| 7 | **运行时注解提升**：`MappingVersion`、`Call`、`Abandoned`、`ResourceBody` 提升为 `RUNTIME` |
| 8 | `Caching` / `Crypto` / `Monitor` / `Threshold` / `Catching` 当前无任何实现，保留策略不变 |
| 9 | **双实现模式**：`web.core.controller.implement-mode`，枚举 `PROXY` / `SUBCLASS`，默认 `PROXY` |
| 10 | 两种模式统一由自定义 `RequestMappingHandlerMapping` 把 `HandlerMethod` 与映射解析统一指向**接口方法** |
| 11 | **配置通道唯一**：`cn.labzen:meta` 的 `@Configured`，不引入 Spring `Environment` / `@ConditionalOnProperty` / `@Value` |
| 12 | 总开关 `web.core.controller.enable-startup-initialize`，默认 `true` |
| 13 | `web.core.controller.scan-packages` 逗号分隔多包；未配置时以 `AutoConfigurationPackages` 为缺省根 |
| 14 | `web.core.controller.implement-class-suffix` 默认 `Impl`，仅 `SUBCLASS` 模式生效 |
| 15 | `web.core.controller.dump-generated-class` 默认 `false`；`PROXY` 导出契约 JSON，`SUBCLASS` 导出 class 文件 |
| 16 | `web.core.controller.strict-validation` 默认 `true`，校验失败使启动失败 |
| 17 | 检测到 APT 残留产物且总开关开启时：WARN + 专用异常，**启动失败** |
| 18 | **标准端点文档**：`web-api` 以 `@StandardEndpoint` 标记，`web-doc` 展开为 OpenAPI 描述 |
| 19 | 文档填充优先级：业务显式 OpenAPI 注解 > 库内置模板 > 空 |
| 20 | `web-processor` 保留源码、停用发布 |
| 21 | `web-doc` **保留并启用**，职责为扩展点驱动；APT 元数据链路停用 |
| 22 | API 日志增强暂时停用：不生成 `ControllerMeta`、不产出 `.meta.json` |
| 23 | 缓存只做进程内幂等，不做跨启动磁盘缓存 |

### 1.3 两类运行时元数据与本方案处置

`ControllerMeta` 与 `DocMetadata` 是两套独立产物，不可混为一谈：

| | `ControllerMeta`（`.meta.json`） | `DocMetadata`（`*ControllerDoc`） |
|---|---|---|
| 生成者 | `MetadataGenerateProcessor` | `DocumentProcessor` |
| 消费方 | `web-core` 的 `LoggableControllerMetaRegistry` → `ApiLogInterceptor` / `ApiLogConfigManager` | `web-doc` 的 `ApiDocMetadataResolver` → OpenAPI 增量合并 |
| 用途 | API 日志：按接口 / 方法 / hash 查端点配置、采样与条件 | 接口文档：Javadoc 描述、类型闭包、结构指纹 |
| 本方案 | **停用**（决策 22），源码保留 | **停用**（决策 21），源码保留 |

停用期间的现状：`LabzenWebComponentRegistrar.java:40-50` 无条件注册 `LoggableControllerMetaRegistry` / `ApiLogConfigManager` / `ApiLogMessageBuilder` / `ApiLogInterceptor` / `ApiLogResponseAdvice`，`LabzenWebConfigurer.java:49-50` 无条件挂载 `ApiLogInterceptor`；`web.log.enabled`（`WebCoreConfiguration.java:131-132`，默认 `false`）只是 `ApiLogInterceptor` 内部的运行时开关。本方案不改动这些类，但不提供任何元数据源，因此：

- `LoggableControllerMetaRegistry.afterSingletonsInstantiated()` 扫描到 0 个 `META-INF/labzen/*.meta.json`，加载空表；
- 业务方即使把 `web.log.enabled` 置为 `true`，也拿不到端点配置，日志增强不生效。方案在该配置开启而元数据为空时输出一条 INFO，说明增强处于停用状态，避免静默失效。

---

## 2. 参考基线回顾（`5562677d^`）

该提交之前的工程是 Kotlin 单模块，启动期方案集中在 `src/main/kotlin/cn/labzen/web/source/` 与 `.../spring/`。

### 2.1 组件与时序

```
META-INF/spring.factories
  └─ ApplicationContextInitializer = LabzenWebContextInitializer
       └─ initialize()：ControllerClassInitializer.scanAndGenerate(configuration)
            └─ Reflections 扫描 → ControllerGenerator.generate() → 类存入 controllerClasses
  └─ EnableAutoConfiguration = LabzenWebComponentRegistrar / LabzenWebConfigurer / LabzenWebMvcRegistration
       └─ LabzenWebComponentRegistrar.registerBeanDefinitions()
            └─ 遍历 ControllerClassInitializer.controllerClasses，逐个 RootBeanDefinition 注册为 Bean
       └─ Spring 常规 RequestMappingHandlerMapping 扫描 Bean 上的 @Controller / @RequestMapping
```

生成发生在容器刷新之前，`LabzenWebComponentRegistrar` 只负责把已生成好的 `Class<?>` 注册成 Bean。

### 2.2 发现与筛选

`ControllerClassInitializer.scanAndGenerate()` 从 `WebConfiguration.controllerPackage()` 取扫描包，用 `org.reflections.Reflections` + `Scanners.TypesAnnotated` 扫描 `@Controller` 与 `@RestController`，筛选条件为"是接口且标注 `@ServiceHandler`"，结果交给 `ControllerGenerator` 逐个生成。

### 2.3 类生成（Javassist）

`ControllerGenerator.generate()`：

1. `ClassPool.getDefault().makeClass("<接口全限定名><suffix>")`，suffix 默认 `Impl`，类名与接口同包；
2. `copyClassAnnotations()`：把接口上的注解原样复制到实现类，排除带 `@LabzenWeb` 元注解的 Labzen 自有注解；
3. `setClassFields()`：加入 `logger` 字段；按 `@ServiceHandler.value` 用 `@Resource` 注入主 Service；扫描接口方法上的 `@CallService` 注入额外 Service；
4. `implementInterfaceMethods()`：只处理带 `@RequestMapping`（含合并注解）的接口方法，交给 `DeclaredInterfaceMethodGenerator`；
5. `generateBaseResourceMethods()`：接口标注 `@BaseResource` 时，追加 create / remove / edit / info / all / find 六个标准 CRUD 方法；
6. `clazz.toClass()` 得到 `Class<?>`；`saveClassFile()` 打开时把 class 文件写盘便于排查。

`ControllerSourceGeneratorHelper` 负责把注解及其成员值（基本类型、枚举、Class、嵌套注解、数组）转换成 Javassist 的 `MemberValue`；`DeclaredInterfaceMethodGenerator` 还负责写 `MethodParametersAttribute` 保留参数名，以及复制方法 / 参数注解。

### 2.4 方法体与版本落型

`DeclaredInterfaceMethodGenerator.generateDeclaredInterfaceMethodBody()`：用 `@CallService` 确定目标 Service 与方法名，否则用主 Service 的同名方法；反射查找同名同参方法并检查返回类型兼容性；生成 `return <field>.<method>($$);`；void 或找不到方法时降级为 `return null;` 并输出 `Status.FIXME` 的 WARN。

版本落型由 `ControllerMappingVersionHelper` 完成：URI → `@APIVersion`；HEADER → 在 `@RequestMapping.produces` 追加 `application/vnd.<vnd>.vN+json`；PARAM → 在 `params` 追加 `version=vN`。

### 2.5 注册

`LabzenWebComponentRegistrar` 遍历 `ControllerClassInitializer.controllerClasses`，用 `RootBeanDefinition(it)` 注册，Bean 名为实现类简单名首字母小写。

### 2.6 与当前体系的差异

| 差异 | 说明 |
|------|------|
| 语言与模块 | 基线是 Kotlin 单模块；当前是 Java 多模块，配置接口为 `WebCoreConfiguration`，注解包为 `cn.labzen.web.api.annotation` |
| 注解体系 | `@ServiceHandler` / `@CallService` / `@BaseResource` / `@Validator` 已不存在；当前是 `@LabzenRestController` + `StandardController` / `SimplestController` / `FileController` + `@Call` / `@MappingVersion` / `@Abandoned` / `@ResourceBody` |
| 保留策略 | 当前这批语义注解为 `SOURCE` / `CLASS`，按决策 7 调整为 `RUNTIME` |
| 生成技术 | Javassist 不在当前依赖中；`web-core` 已带 `byte-buddy` + `objenesis` |
| 装配机制 | 当前 `spring.factories` 只注册 `ApplicationContextInitializer`，三个配置类走 `AutoConfiguration.imports` |
| Bean 名 | 取接口简单名首字母小写 |
| 端点扩充 | 基线支持 `@BaseResource` 追加标准 CRUD；当前按决策 2 不允许凭空生成端点 |

---

## 3. 契约

### 3.1 发现机制与类型来源

要素职责切分：

| 元素 | 职责 |
|---|---|
| `@LabzenRestController` | 发现白名单 + Controller 语义（组合 `@RestController`） |
| `LabzenController` 子接口 | 端点是哪些（方法声明）+ 类型是什么（泛型） |
| `@StandardEndpoint` | 该方法属于哪个标准端点，供文档模板展开 |
| `@Call` / `@MappingVersion` / `@ResourceBody` / `@Abandoned` | 单端点的行为语义 |

```java
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.TYPE)
@RestController
public @interface LabzenRestController {

  /** 同一业务服务类型存在多个 Bean 时用于指定 Bean 名；通常留空 */
  String serviceBeanName() default "";
}
```

注解不承载 `BS` / `RB` / `ID`：强制继承 `LabzenController` 子接口后，类型必然存在于继承链上，再放进注解就形成双源，必然出现不一致。类型解析规则：

| 业务接口继承 | BS | RB | ID |
|---|---|---|---|
| `StandardController<BS, RB, ID>` | 泛型实参 | 泛型实参 | 泛型实参 |
| `SimplestController<BS>` | 泛型实参 | — | — |
| `SimplestController<BS>` + `FileController<RB>` | 泛型实参 | 泛型实参 | — |

`@LabzenRestController` 作为白名单还有一层实际作用：`StandardController` / `SimplestController` / `FileController` 本身也继承 `LabzenController`，只按接口扫描会把框架自身接口一并纳入，加注解即可干净排除。

### 3.2 注解保留策略

端点语义的来源**只有一处：接口方法**。生成物不承载任何注解副本，第三方注解与 labzen 注解的可见性由"`HandlerMethod` 指向接口方法"整体保证。

| 层级 | 读取方式 | 是否需要复制到生成物 |
|---|---|---|
| 类级 `@RestController` / `@RequestMapping` / `@Tag` | `AnnotatedElementUtils` 沿接口搜索 | 否 |
| 方法级 `@GetMapping` / `@Operation` / `@ApiResponse` | `HandlerMethod.getMethod()` = 接口方法 | 否 |
| 参数级 `@PathVariable` / `@RequestParam` / `@RequestBody` / `@Parameter` | `MethodParameter.getExecutable()` = 接口方法 | 否 |
| 参数名 | 接口方法的 `MethodParameters`（parent pom 已全局 `<parameters>true</parameters>`） | 否 |
| 泛型实参 | 接口方法的 `Signature` | 否 |

由此产生两项必须在 P1 落地的配套改动：

1. `StandardController` 的类注释目前表述为"接口方法上声明的所有注解都会在实现类中被擦除"，该表述对应的语义是"labzen-web 语义注解在生成物上被转换为等效的 Spring 语义，其余注解完整保留"，需按此修订；
2. `@ResourceBody` 的类注释同样描述编译期转换语义，需按运行时解析语义修订。

### 3.3 运行时组件的硬约束

- `RequestMappingHandlerMapping.isHandler(Class)` 通过 `AnnotatedElementUtils.hasAnnotation` 判定，沿接口可找到 `@RestController`（来自 `@LabzenRestController` 的元注解）→ 代理类或生成类均满足。
- `LabzenVersionedApiRequestMappingHandlerMapping` 通过 `AnnotatedElementUtils.findMergedAnnotation(method, APIVersion.class)` 读版本；本方案改为直接读接口方法上的 `@MappingVersion`。
- `web-configurer` 的 `/api` 前缀与 URI 版本 HandlerMapping 决定最终 URL。
- `ApiLogInterceptor` 通过 `implClass.getInterfaces()` 反查原接口名（`ApiLogInterceptor.java:161-169`）→ 代理类与生成类都满足；日志增强停用期间该链路不产生输出。

### 3.4 能力清单

**A 发现**：按 `@LabzenRestController` 白名单扫描 `scan-packages`（逗号分隔多包），排除 `cn.labzen.web.api.controller` 下的框架接口；解析继承链上的泛型实参。

**B 建模**：一次性产出 `ControllerContract`——端点列表（方法名、返回类型、参数类型与参数名、HTTP 方法与 URL、版本、绑定形态、调用目标、废弃标记）。

**C 实现**：`PROXY` 与 `SUBCLASS` 两种策略，同一份 `ControllerContract` 驱动；两者都只处理方法体转发，不涉及注解复制。

**D 映射定制**：`@Abandoned` 不注册映射；`@MappingVersion` 按三种 carrier 落型；`/api` 前缀统一处理。

**E 参数绑定**：`@ResourceBody` 按 `resource-binding` 配置落为 JSON 或 FORM 绑定。

**F 文档**：标准端点由 `@StandardEndpoint` 标记 + `web-doc` 模板展开；非标准端点直接读取业务注解。

**G 保护**：APT 残留冲突预检与启动失败；`strict-validation` 硬校验；单接口失败降级。

---

## 4. 关键设计

### 4.1 发现

```java
ClassPathScanningCandidateComponentProvider provider =
    new ClassPathScanningCandidateComponentProvider(false) {
      @Override
      protected boolean isCandidateComponent(AnnotatedBeanDefinition definition) {
        AnnotationMetadata metadata = definition.getMetadata();
        return metadata.isIndependent() && metadata.isInterface();
      }
    };
provider.addIncludeFilter(new AnnotationTypeFilter(LabzenRestController.class));
```

**必须覆写 `isCandidateComponent`**：默认实现要求 `metadata.isConcrete()`，接口恒为 `false`；`isAbstract()` 为 `true` 时还需带 `@Lookup` 方法，因此接口会被全部过滤，扫描结果恒为空。

`web.core.controller.scan-packages` 按 `,` 切分、`trim`、过滤空串后逐个扫描并合并去重。未配置时以 `@SpringBootApplication` 所在包为缺省根，通过 `AutoConfigurationPackages.get(beanFactory)` 取得——该 API 在 `ImportBeanDefinitionRegistrar` 阶段可用。未配置时输出一条 INFO 说明实际扫描根。

### 4.2 建模

`ControllerContractResolver` 一次解析产出 `ControllerContract`：

- `ServiceTarget`：`BS` 泛型实参；`SimplestController<BS>` 与 `StandardController<BS,RB,ID>` 的第一个实参；`FileController` 不引入独立 BS
- `EndpointModel`：方法名、返回类型、参数类型与参数名、HTTP 方法与 URL、版本、绑定形态、调用目标、废弃标记
- 各父接口的泛型实参独立解析，不做跨接口一致性校验

版本落型与参数绑定在建模期算好，实现策略只负责把结果反映到映射信息与方法体分派。

### 4.3 双实现模式

```java
public enum ControllerImplementMode {
  /** JDK 动态代理 */
  PROXY,
  /** ByteBuddy 生成子类 */
  SUBCLASS
}
```

```java
public interface ControllerImplementationStrategy {

  ControllerImplementMode mode();

  /** 产出可注册进容器的 Bean 定义 */
  BeanDefinition materialize(ControllerContract contract, ConfigurableListableBeanFactory beanFactory);
}
```

| 维度 | `PROXY`（默认） | `SUBCLASS` |
|---|---|---|
| 技术 | `Proxy.newProxyInstance` | ByteBuddy `new ByteBuddy().subclass(Object.class).implement(接口)` |
| 方法体 | `InvocationHandler` 反射调用 Service | `MethodDelegation` 到同一个调用处理器 |
| 是否复制注解 | 否 | 否 |
| 是否需 `Signature` 属性 | 否 | 否 |
| 是否需 `MethodParameters` 属性 | 否 | 否 |
| 类名可控 | 否（`$ProxyN`） | 是（`implement-class-suffix`） |
| 反射可见性 | 仅接口 | 生成类 + 接口 |
| 典型用途 | 默认路径 | 框架 / 工具要求真实类、需要反编译排查 |

两种模式的方法签名都只需与接口方法**擦除后描述符一致**（`RB` → 具体类型、`List<ID>` → `List`），因为注解、参数名、泛型签名一律由接口方法提供。

`SUBCLASS` 的 `byte-buddy` 版本由 `spring-boot-dependencies` BOM 提供（`web-core/pom.xml:65-72` 未声明版本），业务方需在 `spring-boot-starter-web` 或等价 BOM 体系下运行。

### 4.4 HandlerMapping 统一定制

```java
public class LabzenControllerHandlerMapping extends RequestMappingHandlerMapping {

  @Override
  protected RequestMappingInfo getMappingForMethod(Method method, Class<?> handlerType) {
    Method endpoint = ControllerMethodResolver.resolve(handlerType, method);
    if (endpoint == null
        || AnnotatedElementUtils.hasAnnotation(endpoint, Abandoned.class)) {
      return null;
    }
    RequestMappingInfo info = createRequestMappingInfo(endpoint);
    if (info == null) {
      return null;
    }
    RequestMappingInfo typeInfo = createRequestMappingInfo(handlerType);
    if (typeInfo != null) {
      info = typeInfo.combine(info);
    }
    info = ControllerVersionResolver.apply(info, endpoint);
    return ControllerPathPrefixResolver.apply(info, handlerType);
  }

  @Override
  protected HandlerMethod createHandlerMethod(Object handler, Method method) {
    Class<?> handlerType = (handler instanceof String name)
        ? obtainApplicationContext().getType(name)
        : handler.getClass();
    Method endpoint = ControllerMethodResolver.resolve(handlerType, method);
    return super.createHandlerMethod(handler, endpoint != null ? endpoint : method);
  }
}
```

`resolve(handlerType, method)` 从 `handlerType` 的接口层次按"方法名 + 参数类型列表"匹配接口方法；匹配不到时返回 `null`，交由原有逻辑处理。

关键点：

- `createHandlerMethod`、`registerHandlerMethod`、`detectHandlerMethods`、`isHandler`、`getMappingForMethod` 均为 `protected`，Spring 6.2.19 已核实可覆写；
- `isHandler` 无需覆写，`AnnotatedElementUtils` 沿接口即可命中 `@RestController`；
- `@Abandoned` 返回 `null` 即不注册映射，请求落 404；
- 映射解析与 `HandlerMethod` 创建都用接口方法，两个阶段行为一致。

`LabzenWebMvcRegistration.getRequestMappingHandlerMapping()` 改为始终返回该实现，API 版本落型由 `ControllerVersionResolver` 承担，`LabzenVersionedApiRequestMappingHandlerMapping` 的职责并入该类。

### 4.5 版本落型

`@MappingVersion` 提升为 `RUNTIME` 后，在映射解析阶段直接读取：

| `api-version.carrier` | 落型 |
|---|---|
| `URI` | `paths` 前置 `api-version.prefix` + 版本号 |
| `HEADER` | `produces` 追加 `application/vnd.<header-vnd>.v<版本号>+json` |
| `PARAMETER` | `params` 追加 `<param 名>=v<版本号>` |
| `DISABLE` | 跳过 |

方法未标注 `@MappingVersion` 时使用 `core.controller.version.base`（默认 1）；类级与方法级都支持，方法级优先。`@APIVersion` 不再需要由本方案生成，仍保留供既有代码显式声明。

三种 carrier 全部在映射解析阶段处理，不再依赖编译期把值写进 `produces` / `params`。

### 4.6 参数绑定

`@ResourceBody` 提升为 `RUNTIME` 后由 `ResourceBodyArgumentResolver` 解析：

- `supportsParameter`：参数标注 `@ResourceBody`，且未同时显式声明 Spring 绑定注解（显式声明优先）；
- `resolveArgument`：`resource-binding = JSON` 时委托 `RequestResponseBodyMethodProcessor`，`FORM`（默认）时委托 `ModelAttributeMethodProcessor`；
- 插入位置：`LabzenWebMvcRegistration.initPageableArgumentResolver` 处，置于解析器链最前。

GET 入口不存在请求体，建模期对 GET 方法使用 `@ResourceBody` 输出 WARN 并跳过该注解语义。

### 4.7 命名与注册

- Bean 名：接口简单名首字母小写（`MenuController` → `menuController`），与实现模式与类名后缀无关。
- `SUBCLASS` 类名：`<接口全限定名><suffix>`，与接口同包，`suffix` 取 `implement-class-suffix`，默认 `Impl`。
- 注册：`RootBeanDefinition` + `setInstanceSupplier`（`PROXY`）或 `setBeanClass`（`SUBCLASS`）。
- 若容器中已存在同名 Bean，输出明确诊断，不静默覆盖。

### 4.8 冲突处理

`enable-startup-initialize = true` 且预检命中 APT 残留产物时：先输出带完整命中清单的 WARN，随后抛出 `ConflictingControllerImplementationException`，异常消息复述清单与处置建议，使**启动失败**。

`enable-startup-initialize = false` 时不检测、不实现、不失败。

### 4.9 校验策略（`strict-validation`）

| 校验项 | 时机 | 失败处理 |
|---|---|---|
| 标注 `@LabzenRestController` 但未继承任何 `LabzenController` 子接口 | 建模期 | 启动失败 |
| `BS` 无法从继承链解析（含未继承 `SimplestController` / `StandardController`） | 建模期 | 启动失败 |
| `BS` 在容器中无法按类型解析（或 `serviceBeanName` 指定的 Bean 不存在） | 建模期 | 启动失败 |
| `@Call(target = ..., method = ...)` 目标类不存在该同名方法 | 建模期 | 启动失败 |
| 目标方法参数个数 / 类型不可赋值、返回类型不兼容 | 建模期 | 启动失败 |
| 端点方法既无 `@RequestMapping` 系列注解也非标准端点 | 建模期 | 启动失败 |
| 单接口实现或代理创建抛内部异常 | 注册期 | WARN + 跳过，继续其余接口 |

`strict-validation = false` 时上表"启动失败"降级为 WARN 并跳过该端点，供过渡期使用。

`RB` 在不同父接口间取值不同不视为错误（决策 4），不参与校验。

### 4.10 文档与元数据

- **标准端点**：`StandardController` / `FileController` 的方法标注 `@StandardEndpoint`，`web-doc` 以 `StandardEndpointOperationCustomizer` 按 `kind` 展开 summary / description / responses / parameters。
- **填充优先级**：业务显式 `@Operation` / `@ApiResponse` / `@Parameter` > 库模板 > 空；已声明内容不覆盖。
- **非标准端点**：直接读取接口方法上的 OpenAPI 注解，无需库参与。
- **模型文档**：请求 / 响应 DTO 的字段级注解来自 DTO 类本身，与实现模式无关。
- **不生成**：`*ControllerDoc`、`@LabzenApiDoc`、`ControllerMeta`、`META-INF/labzen/*.meta.json`。

### 4.11 SPI

| SPI | 职责 |
|-----|------|
| `ControllerInterfaceLocator` | 自定义发现范围与过滤规则 |
| `ControllerContractResolver` | 自定义接口 → 端点契约的解析（泛型、注解语义、版本、绑定） |
| `ControllerImplementationStrategy` | 自定义实现方式（`PROXY` / `SUBCLASS` / 业务方实现） |
| `ControllerInvocationStrategy` | 自定义方法体分派（调用目标、包装、兜底、废弃） |

默认实现由 `web-core` 提供，通过 `ServiceLoader` 加载。

### 4.12 失败降级

单个接口的实现失败输出带完整堆栈的 WARN（scene 使用 `LOGGER_SCENE_WEB_INIT`），跳过该接口继续处理其余接口。校验失败与 APT 残留冲突属于配置错误，按 4.8 / 4.9 使启动失败，两者规则不冲突。

---

## 5. 目标架构

### 5.1 时序

```
[刷新前] LabzenWebContextInitializer (ApplicationContextInitializer)
   │
   ├─ 0 读取 WebCoreConfiguration（cn.labzen:meta 唯一通道）
   ├─ 1 enable-startup-initialize = false → 整条链路结束
   └─ 2 预检 APT 残留（主判据）；命中 → WARN + 异常，启动失败
[Bean 定义注册] LabzenWebComponentRegistrar (ImportBeanDefinitionRegistrar)
   │
   ├─ 3 判断开关（再次读取配置）
   ├─ 4 解析 scan-packages 或取 AutoConfigurationPackages 缺省根
   ├─ 5 发现：@LabzenRestController 白名单 + 接口继承校验
   ├─ 6 建模：ControllerContract（含 strict-validation）
   ├─ 7 兜底预检：按接口定点探测残留实现类
   ├─ 8 实现：按 implement-mode 选择策略，产出 BeanDefinition
   ├─ 9 注册 Bean（Bean 名 = 接口简单名首字母小写）
   └─ 10 dump-generated-class 开启时写出诊断产物
[refresh] LabzenControllerHandlerMapping
   ├─ isHandler：沿接口命中 @RestController
   ├─ getMappingForMethod：接口方法 + @Abandoned 过滤 + 版本落型 + 路径前缀
   └─ createHandlerMethod：HandlerMethod 指向接口方法
[文档] web-doc 扩展点：OperationCustomizer / GlobalOpenApiCustomizer / ModelConverter
[请求期] 现有 Filter / 拦截器 / 参数解析器 / ResponseBodyAdvice 链路不变
```

### 5.2 组件清单（建议包名 `cn.labzen.web.startup`）

| 组件 | 输入 | 输出 |
|------|------|------|
| `AptArtifactDetector` | classpath 资源、已发现接口 | 命中清单 |
| `ControllerInterfaceScanner` | 多包路径、ClassLoader | `Set<Class<?>>` 接口 |
| `ControllerContractResolver` | 接口 + 配置 | `ControllerContract` |
| `ControllerContractValidator` | `ControllerContract` + `BeanFactory` | 校验结果 |
| `ProxyControllerStrategy` | `ControllerContract` | `BeanDefinition` |
| `SubclassControllerStrategy` | `ControllerContract` | `BeanDefinition` |
| `ControllerInvocationHandler` | 接口方法、注入的 Service | 方法返回值 |
| `ControllerMethodResolver` | handlerType、方法 | 接口方法 |
| `ControllerVersionResolver` | `RequestMappingInfo`、接口方法 | `RequestMappingInfo` |
| `GeneratedArtifactDumper` | 契约或字节码 | 诊断产物 |

`web-core` 内的新增组件：

| 组件 | 职责 |
|------|------|
| `LabzenControllerHandlerMapping` | 4.4 的映射定制 |
| `ResourceBodyArgumentResolver` | 4.6 的参数绑定 |

### 5.3 缓存与诊断

进程内缓存（必需）：

| 缓存对象 | Key | 目的 |
|----------|-----|------|
| 扫描结果 | ClassLoader + 包路径集合 | 一次启动只扫一次 classpath |
| 建模结果 | 接口 `Class<?>` | 发现与实现共享同一次反射解析 |
| 接口方法解析 | handlerType + 方法 | 映射解析与 `HandlerMethod` 创建复用 |
| 实现产物 | 接口 `Class<?>` | 幂等，防止重复注册导致 Bean / URL 冲突 |

生命周期约束：

- Key 必须包含接口所在 `ClassLoader`；缓存挂在 ClassLoader 作用域上或使用 `WeakHashMap<ClassLoader, Cache>`，保证 DevTools 重启、热部署时旧 Class 不被复用；
- 缓存只活在单次启动内，应用退出即消失；不存在静态 Holder 长期持有动态 Class 的问题。

不做跨启动磁盘缓存：接口数量级为几十个，生成耗时在几十到几百毫秒，不是启动瓶颈；失效条件覆盖接口签名、注解及属性值、父接口、依赖 Service、框架版本与 classpath；业务方当前的痛点正是"产物 / 缓存陈旧"的不确定性，再引入磁盘缓存会放大该类问题。

诊断产物（`dump-generated-class`，默认 `false`）：

| 模式 | 产物 | 位置 |
|---|---|---|
| `PROXY` | 契约 JSON（接口、端点、版本、绑定、调用目标） | `target/labzen-generated/` |
| `SUBCLASS` | class 文件 | `target/labzen-generated/` |

诊断产物**绝不作为启动加载源**，每次启动都重新生成。

边界：Spring AOT / GraalVM native image 下启动期动态实现不兼容，需要另设编译期路线，本方案不覆盖。

---

## 6. 配置与预检

### 6.1 配置项

运行时配置为 `@Configured(namespace = "web")` 接口 `WebCoreConfiguration`，新增十一项：

```java
/** 是否在应用启动期发现 Controller 接口并产出实现。 */
@Item(path = "core.controller.enable-startup-initialize", required = false, defaultValue = "true")
boolean enableStartupInitialize();

/** Controller 实现方式。 */
@Item(path = "core.controller.implement-mode", required = false, defaultValue = "PROXY")
ControllerImplementMode controllerImplementMode();

/** SUBCLASS 模式的类名后缀。 */
@Item(path = "core.controller.implement-class-suffix", required = false, defaultValue = "Impl")
String controllerImplementClassSuffix();

/** Controller 接口扫描包，英文逗号分隔多个包路径。 */
@Item(path = "core.controller.scan-packages", required = false, defaultValue = "")
String controllerScanPackages();

/** 是否把诊断产物写入 target/labzen-generated，仅用于排查。 */
@Item(path = "core.controller.dump-generated-class", required = false, defaultValue = "false")
boolean controllerDumpGeneratedClass();

/** 是否对建模结果执行硬校验，校验失败使启动失败。 */
@Item(path = "core.controller.strict-validation", required = false, defaultValue = "true")
boolean controllerStrictValidation();

/** @ResourceBody 的绑定方式，FORM 或 JSON。 */
@Item(path = "core.controller.resource-binding", required = false, defaultValue = "FORM")
String controllerResourceBinding();

/** 是否启用 API 版本控制。 */
@Item(path = "core.controller.version.enable", required = false, defaultValue = "true")
boolean controllerVersionEnabled();

/** 未标注 @MappingVersion 时的默认版本号。 */
@Item(path = "core.controller.version.base", required = false, defaultValue = "1")
int controllerVersionBase();

/** HEADER 模式下 vnd 名称。 */
@Item(path = "core.controller.version.header-vnd", required = false, defaultValue = "app")
String controllerVersionHeaderVnd();

/** PARAMETER 模式下的版本参数名。 */
@Item(path = "core.controller.version.param", required = false, defaultValue = "version")
String controllerVersionParam();
```

对应 `labzen.yml`：

```yaml
web:
  core:
    controller:
      enable-startup-initialize: true
      implement-mode: PROXY
      implement-class-suffix: Impl
      scan-packages: com.example.order,com.example.user
      dump-generated-class: false
      strict-validation: true
      resource-binding: FORM
      version:
        enable: true
        base: 1
        header-vnd: app
        param: version
```

配置通道只有 `cn.labzen:meta` 的 `@Configured`。门控在 `LabzenWebContextInitializer.initialize()` 与 `LabzenWebComponentRegistrar.registerBeanDefinitions()` 中各自读取（配置代理读取无副作用），不依赖跨阶段状态传递。

`core.controller.version.*` 与 `core.controller.resource-binding` 收敛了原先分散在 `labzen.web.config` 的编译期配置项，`WebCoreConfiguration.java:23-27` 记录的"编译期 / 运行时双份配置需同步"问题由此消除。

### 6.2 预检判据

目标：判断业务方 classpath 上是否存在 APT 已生成的 Controller 实现类。

**不可用的判据**：`ClassCreator` 追加的 `@Generated` 来自 `javax.annotation.processing.Generated`，其 `@Retention` 为 `SOURCE`，运行时反射读不到。

按执行阶段划分：

| 阶段 | 判据 | 依据 | 成本 |
|--------|------|------|------|
| Initializer | `classpath*:META-INF/labzen/*.meta.json` 存在 | `MetadataGenerateProcessor` 的独有产物 | 一次资源匹配 |
| Initializer | 显式配置 `scan-packages` 时，扫描 `*ControllerDoc` 类 | `DocumentProcessor` 产物，`@LabzenApiDoc` 为 RUNTIME | 限定包扫描 |
| Registrar | 对已发现接口按 `implement-class-suffix` 定点 `Class.forName`，命中且 `implements` 该接口 | 实现类契约 | 按接口定点探测 |

`AutoConfigurationPackages.get(beanFactory)` 在 Initializer 阶段不可用（`ConfigurationClassPostProcessor` 尚未执行），因此缺省扫描根相关的兜底判据只能在 Registrar 阶段执行。

`*ControllerDoc` 判据依赖 APT 侧 `processor.doc.enabled = true`；该开关关闭时漏检，由 `.meta.json` 与 Registrar 兜底覆盖。

任一判据命中即视为"存在 APT 产物"，命中清单（资源路径或类名）随 WARN 输出。

### 6.3 触发条件与日志

```
条件：enable-startup-initialize == true  且  AptArtifactDetector 命中
动作：WARN 输出完整清单 → 抛 ConflictingControllerImplementationException 使启动失败
```

日志使用 `Loggers.getLogger(...)` + `scene(LOGGER_SCENE_WEB_INIT)`（与 `LabzenWebContextInitializer` / `LabzenWebConfigurer` 现有风格一致）：

```
检测到 web-processor APT 已生成的 Controller 实现类（{n} 项）：{清单}；
当前 web.core.controller.enable-startup-initialize=true，编译期与启动期两套实现会映射同一 URL，启动终止。
请移除业务方构建中的 web-processor / annotationProcessorPaths 条目并清理残留产物，
或将 enable-startup-initialize 置为 false。
```

异常消息复述同一清单与建议，便于在启动失败堆栈中直接定位。

### 6.4 行为矩阵

| `enable-startup-initialize` | 存在 APT 产物 | 行为 |
|------------------------------|----------------|------|
| true | 是 | WARN + `ConflictingControllerImplementationException`，启动失败 |
| true | 否 | 正常执行启动期实现 |
| false | 是 | 不检测、不实现、不失败 |
| false | 否 | 不实现；启动时无 Controller 实现，需业务方确认这是预期状态 |

### 6.5 业务方迁移

1. 升级到含 `@LabzenRestController` 与 RUNTIME 语义注解的版本，**重新编译全部业务 Controller 接口**（`SOURCE` / `CLASS` 保留的注解不会进入旧 class 文件）；
2. `maven-compiler-plugin` 的 `annotationProcessorPaths` 移除 `web-processor` 条目；
3. 移除 `web-doc` 之外不再需要的 APT 相关依赖，清理 `target` / `out` 下残留的 `*Impl.class`、`*ControllerDoc.class` 与 `META-INF/labzen/*.meta.json`；
4. 每个业务 Controller 接口补标 `@LabzenRestController`，确认已继承 `SimplestController` / `StandardController` / `FileController` 之一；
5. 保持 `enable-startup-initialize` 默认 `true`；残留未清理时由 6.3 的启动失败给出明确提示。

---

## 7. 模块处置

### 7.1 `web-processor`

| 项 | 状态 |
|---|---|
| 业务方引入 | 不再引入，不参与业务方编译 |
| 源码与测试 | 保留，仍参与本地 reactor 编译验证 |
| 发布 | 略过 |
| 发布配置 | `web-processor/pom.xml` 增加 `maven-deploy-plugin` 的 `<skip>true</skip>` |

根 `pom.xml:22-33` 已对 aggregator 配置 `maven-deploy-plugin` 的 `<skip>true</skip>`；外部 `cn.labzen:parent:21.3` 在 `<build><plugins>` 中为子模块启用 `maven-deploy-plugin` 与 `central-publishing-maven-plugin`（`extensions=true`）。需同时核对 `central-publishing-maven-plugin` 的产物收集范围，若仍把该模块产物纳入发布包，需按其配置排除或在发布 profile 中排除。

### 7.2 `web-doc`

| 项 | 状态 |
|---|---|
| 模块 | 保留并启用 |
| APT 元数据链路 | 停用：`ApiDocMetadataResolver` 不再获得 `*ControllerDoc`，自然空转 |
| 现有扩展点 | 保留：`LabzenOperationCustomizer`、`WebDocModelConverter`、`LabzenGlobalOpenApiCustomizer`、`LabzenServerBaseUrlCustomizer` |
| 新增 | `StandardEndpointOperationCustomizer`：按 `@StandardEndpoint` 展开标准端点文档 |
| 发布 | 正常发布 |

标准端点文档的展开逻辑：

```java
@Override
public Operation customize(Operation operation, HandlerMethod handlerMethod) {
  StandardEndpoint marker = AnnotatedElementUtils.findMergedAnnotation(
      handlerMethod.getMethod(), StandardEndpoint.class);
  if (marker == null) {
    return operation;
  }
  return StandardEndpointDocTemplates.merge(marker.value(), operation);
}
```

`merge` 只填充业务方未显式声明的字段，已声明的 summary / description / responses / parameters 保持原值。

### 7.3 API 日志增强

| 项 | 状态 |
|---|---|
| 元数据生成 | 停用：不生成 `ControllerMeta`、不产出 `META-INF/labzen/*.meta.json` |
| 现有组件 | 保留：`LoggableControllerMetaRegistry` / `ApiLogConfigManager` / `ApiLogMessageBuilder` / `ApiLogInterceptor` / `ApiLogResponseAdvice` 仍按 `LabzenWebComponentRegistrar.java:40-50` 注册 |
| 运行时表现 | 注册表加载空表；`web.log.enabled = true` 时输出 INFO 说明增强处于停用状态 |

---

## 8. 实施计划

| 阶段 | 交付 | 验收 |
| --- | --- | --- |
| P0 设计确认 | 本文档决策记录（23 项） | 无代码改动 |
| P1 注解与配置 | `@LabzenRestController`（组合 `@RestController`，RUNTIME）；`@StandardEndpoint`；`MappingVersion` / `Call` / `Abandoned` / `ResourceBody` 提升 RUNTIME；`StandardController` / `ResourceBody` 类注释修订；十一项配置 | 注解启动期可反射读取；配置默认值正确；存量业务接口重新编译后注解可见 |
| P2 开关与预检 | `AptArtifactDetector`；专用异常；WARN 与启动失败；行为矩阵单测 | 四种开关组合符合 6.4；冲突时启动失败且异常消息含清单 |
| P3 发现与建模 | 覆写 `isCandidateComponent` 的扫描器；多包与缺省根；泛型解析；`ControllerContract`；`strict-validation` | 多包解析正确；三类父接口泛型与方法注解正确；六类校验项均能触发启动失败 |
| P4 PROXY 与映射定制 | `ProxyControllerStrategy`；`ControllerInvocationHandler`；Bean 注册；`LabzenControllerHandlerMapping`（4.4）；版本落型（4.5） | 端点可访问；`@Abandoned` 落 404；三种 carrier 版本正确；`/api` 前缀正确 |
| P5 SUBCLASS | `SubclassControllerStrategy`；`implement-class-suffix`；诊断 class 落盘 | 与 P4 行为等价；类名与后缀符合配置 |
| P6 参数绑定与文档 | `ResourceBodyArgumentResolver`；`web-doc` 的 `StandardEndpointOperationCustomizer` | FORM / JSON 切换生效；标准端点文档完整且不覆盖业务声明 |
| P7 停用与发布 | `web-processor` 发布跳过与产物排除；`web-doc` 恢复发布；日志增强停用提示 | 发布产物含 `web-doc`、不含 `web-processor` |
| P8 业务方切换与回归 | 业务方按 6.5 迁移 | NextDoc4j 实测项全部通过；IDEA 增量编译与 Rebuild 连续多次通过；全量 `mvn clean verify` 通过 |

P4 与 P5 共用同一套建模与映射定制，P5 必须在 P4 之后。P6 可与 P5 并行。

### 8.1 必须实测的项目（P8 前置）

| # | 实测内容 | 判定 |
|---|---|---|
| 1 | 业务接口方法上的 `@Operation` 出现在 `/v3/api-docs` | 通过 / 需 `OperationCustomizer` 补齐 |
| 2 | 类级 `@Tag` 出现在 `/v3/api-docs` | 通过 / 需 `GlobalOpenApiCustomizer` 补齐 |
| 3 | 请求体 DTO 的字段级 `@Schema` 出现在 schema | 预期通过 |
| 4 | 无显式 name 的 `@RequestParam` 的参数名出现在 OpenAPI `name` 字段 | 通过 |
| 5 | NextDoc4j 未对 `beanType` 执行 `getDeclaredMethods()` 遍历 | 通过 / 需额外投影 |
| 6 | `@Validated` 引发的 AOP 代理叠加后，`getInterfaces()` 与 `Method.invoke` 链路正常 | 通过 |

第 1、2、5 项任一不通过时，按下表处理：

| 不通过项 | 处理 |
|---|---|
| 1 / 2 | 在 `web-doc` 扩展点中从 `handlerMethod.getMethod()` 投影注解值 |
| 5 | 在 `LabzenControllerHandlerMapping` 中暴露 `beanType → 接口` 的映射供扩展点使用 |

---

## 9. 验收清单

1. 业务方编译期 classpath 上不存在 `web-processor` 的 `Processor` SPI；IDEA 增量编译与 Rebuild 连续多次通过。
2. 每个标注 `@LabzenRestController` 的业务接口产出一个且仅一个实践物（代理或生成类），Bean 名为接口简单名首字母小写，可由 `getBeanNamesForAnnotation(Controller.class)` 发现。
3. 未继承 `LabzenController` 子接口但标注 `@LabzenRestController` 的接口，启动失败并给出明确错误。
4. `PROXY` 与 `SUBCLASS` 两种模式的端点行为完全一致（URL、参数绑定、返回值、`@Abandoned` 落 404）。
5. 接口方法上的 `@Operation` / `@Tag` / `@Parameter` 与参数名在 NextDoc4j 中可见（8.1 实测项 1–4 通过）。
6. 请求体 DTO 的字段级文档不受实现模式影响。
7. 标准端点（`create` / `edit` / `remove` / `removes` / `info` / `find` / `exports` / `imports` / `importTemplate`）具备文档描述，且业务方显式声明优先于库模板。
8. `@MappingVersion` 在 `URI` / `HEADER` / `PARAMETER` 三种 carrier 下落型正确，未标注时使用 `version.base`。
9. `@ResourceBody` 在 `resource-binding = FORM` / `JSON` 下分别落为表单绑定与请求体绑定；显式 Spring 绑定注解优先。
10. `@Call(target, method)` 与默认同名调用均生效；目标方法不存在时按 `strict-validation` 启动失败。
11. 不生成 `*ControllerDoc` / `@LabzenApiDoc` / `ControllerMeta` / `.meta.json`；`web.log.enabled = true` 时输出增强停用 INFO。
12. 单个接口实现失败不中断启动，WARN 含完整堆栈；APT 残留冲突时 WARN 后抛 `ConflictingControllerImplementationException`。
13. `scan-packages` 逗号分隔多包与缺省扫描根都生效；诊断产物默认关闭且不作为加载源。
14. 进程内缓存按 ClassLoader 隔离，DevTools 重启不复用旧 Class；无跨启动磁盘缓存。
15. 开关四种组合符合 6.4；配置唯一来源为 `cn.labzen:meta`。
16. 发布产物含 `web-doc`、不含 `web-processor`。
17. 全量 `mvn clean verify` 通过；父 pom 的 `testFailureIgnore=true` 要求逐份核对 surefire 报告，不能只看退出码。

---

## 10. 设计状态

23 项决策已全部确认，无剩余待确认事项。

实施期需要现场核实的有两类：

1. 8.1 的六项 NextDoc4j 实测，均有明确的不通过处理路径；
2. `central-publishing-maven-plugin` 的模块产物排除写法，在 P7 落地。

---

## 附录 A：参考基线文件清单（`5562677d^`）

| 类别 | 文件 |
|------|------|
| 启动入口 | `spring/LabzenWebContextInitializer.kt`、`spring/LabzenWebComponentRegistrar.kt`、`META-INF/spring.factories` |
| 发现与模型 | `source/ControllerClassInitializer.kt`、`source/beans.kt` |
| 类生成 | `source/ControllerGenerator.kt`、`source/ControllerSourceGeneratorHelper.kt` |
| 方法生成 | `source/ControllerMethodGenerator.kt`、`source/methods/DeclaredInterfaceMethodGenerator.kt`、`source/methods/AbstractBaseResourceMethodsGenerator.kt`、`BaseResource{Create,Edit,Find,Info,Remove,All}MethodGenerator.kt` |
| 版本 | `source/ControllerMappingVersionHelper.kt` |
| 配置 | `meta/WebConfiguration.kt` |
| 注解 | `annotation/ServiceHandler.kt`、`CallService.kt`、`BaseResource.kt`、`LabzenWeb.kt`、`MappingVersion.kt`、`runtime/APIVersion.kt` 等 |

## 附录 B：当前代码位置索引

| 主题 | 位置 |
|------|------|
| 运行时配置接口 | `web-core/src/main/java/cn/labzen/web/meta/WebCoreConfiguration.java` |
| 启动入口 | `web-core/src/main/java/cn/labzen/web/spring/LabzenWebContextInitializer.java` |
| Bean 注册 | `web-core/src/main/java/cn/labzen/web/spring/LabzenWebComponentRegistrar.java` |
| API 日志组件注册 | `web-core/src/main/java/cn/labzen/web/spring/LabzenWebComponentRegistrar.java:40-50` |
| 拦截器挂载 | `web-core/src/main/java/cn/labzen/web/spring/LabzenWebConfigurer.java:46-54` |
| MVC 注册 | `web-core/src/main/java/cn/labzen/web/spring/LabzenWebMvcRegistration.java` |
| 版本 HandlerMapping | `web-core/src/main/java/cn/labzen/web/spring/runtime/LabzenVersionedApiRequestMappingHandlerMapping.java` |
| API 日志拦截器 | `web-core/src/main/java/cn/labzen/web/log/ApiLogInterceptor.java:161-169` |
| ByteBuddy 现有用法 | `web-core/src/main/java/cn/labzen/web/paging/internal/PageableDelegator.java:96-115` |
| Spring 装配清单 | `web-core/src/main/resources/META-INF/spring.factories`、`.../AutoConfiguration.imports` |
| 标准接口族 | `web-api/src/main/java/cn/labzen/web/api/controller/{LabzenController,StandardController,SimplestController,FileController}.java` |
| 语义注解 | `web-api/src/main/java/cn/labzen/web/api/annotation/{MappingVersion,Call,Abandoned,ResourceBody}.java` |
| 文档注解 | `web-api/src/main/java/cn/labzen/web/api/doc/LabzenApiDoc.java`、`.../annotation/runtime/APIVersion.java` |
| 文档扩展点 | `web-doc/src/main/java/cn/labzen/web/doc/spring/{LabzenOperationCustomizer,WebDocModelConverter,LabzenGlobalOpenApiCustomizer}.java` |
| 发布配置 | `pom.xml:22-33`、`cn.labzen:parent:21.3`（`maven-deploy-plugin` / `central-publishing-maven-plugin`） |
| 相关评估 | `.archives/apt-lombok-idea-compilation-assessment.md`、`.archives/compiler-requirement-javac.md` |
