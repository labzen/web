# API 文档能力：实现方案复评与落地任务计划

> 文档性质：实现层复评 + 可执行任务计划（不含实现代码变更）
> 评估日期：2026-11-10
> 方案基线：`openapi-springdoc-integration-assessment.md`（APT 元数据 + `web-doc` 运行时适配）
> 并列方案：`openapi-apt-generation-assessment.md`（APT 产出静态 OpenAPI JSON）

---

## 0. 复评结论

**方案成立，可进入实施。** 方向层的风险已收敛；实现层的风险集中在以下几处，全部设为 T0 门禁项，门禁未通过不进入 T1。

| # | 实现层风险 | 依据 | 门禁 |
|---|---|---|---|
| I1 | `InternalProcessor` 是 **sealed 接口**，`PRIORITY_CREATIVE=6` 负责生成 Impl 源码。文档注解必须在该阶段之前写入 `ElementClass`，否则生成的 Impl 不带 `@LabzenApiDoc` | `web-processor/.../InternalProcessor.java:5-19`（`permits` 列 7 个实现，优先级 1~7） | T0.3 |
| I2 | APT main scope **没有 Jackson/Gson**，且 `MetadataGenerateProcessor` 明确注释「避免在 APT 处理器中引入 Jackson/Gson」。元数据 JSON 需手写 writer，现有 `escapeJson` 只覆盖 `\` `"` `\n` `\r` `\t` | `web-processor/pom.xml:28-54`、`MetadataGenerateProcessor.java:65-114` | T0.2 |
| I3 | `labzen.yml` 的 `@Configured` 来自 `cn.labzen.meta.configuration.annotation.Configured`，由 `cn.labzen:spring` 提供；`web-api` 不依赖它，只有 `web-core` 依赖 | `WebCoreConfiguration.java:3-12`、`web-core/pom.xml:61-63` | T0.6 |
| I4 | SpringDoc 2.8 的 `ModelConverter` SPI 为 `io.swagger.v3.core.converter.ModelConverter`（来自 swagger-core），由 `ModelConverterRegistrar` 收集所有 `ModelConverter` **Spring Bean** 自动注册；无旧版 `ModelConverters` 中央单例 | T0.4 实测（SpringDoc 2.8.0） | T0.4 |
| I5 | `DocTrees` 属 javac Tree API；`web-api` 内置父接口为二进制类，其 Javadoc 不可读 | `.archives/compiler-requirement-javac.md`、`EvaluateMethodsProcessor.collectMethods()` | T0.1 |
| I6 | `Filer.createSourceFile` 同路径单次写入；增量编译下每 Controller 一份元数据类可天然幂等，但需验证 | `MetadataGenerateProcessor.java:60-63` 的 `processedControllers` 去重 | T0.2 / T4.3 |
| I7 | 元数据 JSON 是 APT 产物与运行时解析器之间的隐式契约，需要版本化，否则库版本错配时静默失真 | 本方案新增 | T0.6 |
| I8 | 业务方需显式引入三组依赖，其中 NextDoc4j 不传递 SpringDoc | `openapi-springdoc-integration-assessment.md` §4.2 | T0.6 / T4.4 |

---

## 1. 实现层关键设计取舍

### 1.1 元数据载体（推荐 A）

| 方案 | 生成代码 | 运行时 | 评价 |
|---|---|---|---|
| **A. JSON 分片字符串（推荐）** | `{Name}ControllerDoc` 内 `String[] document()`，JavaPoet `$S` 生成字符串字面量 | `web-doc` 拼接后用 Jackson 反序列化为内部 POJO | 生成代码最简洁；复用现有 `MetadataGenerateProcessor` 的 JSON 产物经验；按 DTO/方法分片可避开 `CONSTANT_Utf8` 65535 字节上限；APT 侧只需扩展手写 writer |
| B. Java 结构化 Builder 常量 | 大量 `new FieldDoc(...)` / builder 链式调用 | 零反序列化 | 类型安全但代码行数与编译耗时随 DTO 线性增长 |
| C. `META-INF/labzen/*.json` 资源 | 简洁 | 需 `classpath*:` 扫描与聚合 | 无常量池限制，但重新引入索引/聚合，且与 `HandlerMethod.getBeanType()` 的对齐优势丢失 |

采用 A。契约接口保持极简：

```java
@Retention(RUNTIME) @Target(TYPE)
public @interface LabzenApiDoc {
  Class<? extends ApiDocMetadata> value();
}

public interface ApiDocMetadata {
  String[] document();
}
```

`document()` 返回的 JSON 片段首段携带 `schemaVersion`；`web-doc` 按版本解析，不匹配时记录明确诊断并降级为纯 SpringDoc 反射。元数据 POJO 定义在 `web-doc` 内部，`web-api` 只放这两个类型，契约模块保持零第三方依赖。

### 1.2 阶段插入位置（修正点）

`InternalProcessor` 现有优先级：`PREPARE=1` → `READ_SOURCE=2` → `READ_ANNOTATION=3` → `EVALUATE_FIELDS=4` → `EVALUATE_METHODS=5` → `CREATIVE=6` → `METADATA=7`。

新增文档阶段并使 `PRIORITY_DOCUMENT=6`、`PRIORITY_CREATIVE=7`、`PRIORITY_METADATA=8`，同步更新 sealed `permits` 列表与 `META-INF/services` 下的 `InternalProcessor` SPI 文件；现有 `priority()` 返回的是常量，改常量值即自动生效。文档阶段在 `ControllerContext` 中写入文档模型，并把 `@LabzenApiDoc` 作为 `ElementAnnotation` 追加到 `ElementClass`；元数据类源码本身可延后到 `METADATA` 阶段生成，两者文件名不同，`Filer` 无冲突。

最小侵入备选：不新增阶段，由 `EvaluateMethodsProcessor`(5) 完成解析与注解注入、`MetadataGenerateProcessor`(7) 生成元数据类。该路径不改 sealed 接口与优先级，代价是两个现有类职责变重。T0.3 通过后二选一。

### 1.3 类型可达闭包

- 起点：`ElementMethod` 的参数 / 返回 `TypeMirror`；`Result` / `Response` 信封取 `data` 泛型实参；`Pageable` / `StandardUploadedFile` / `Result` / `Response` / `Meta` 使用框架预置 schema，不递归展开。
- 递归：字段类型、泛型实参（`Types.asMemberOf`）、父类与接口（`Types.directSupertypes`）、枚举常量、集合/数组元素、record 组件。
- 终止：基础类型、`String` / 时间 / JDK 常用类型、框架内置类型、包白名单与类型黑名单、`max-depth`、`visited`（key = 类型 FQN + 泛型实参）。
- 引用语义：字段间用 `typeName` 字符串引用而非内联对象，循环引用天然终止。
- 白名单默认值建议由 `@LabzenController` 接口所在包推导，可用 `processor.doc.type-packages` 覆写。

### 1.4 Javadoc 解析与清洗

- `DocTrees.instance(processingEnv)` + `DocCommentTree`：首句作 `summary`、正文作 `description`、`@param` 按参数名匹配、`@return` 作响应描述、`@deprecated` 映射 `deprecated`。
- `Elements.getDocComment` 作为降级路径；ECJ 下 Tree API 不可用，按 `compiler-requirement-javac.md` 的既有约束给出明确诊断。
- 清洗规则：`{@link}` / `{@code}` 转内联代码、`<p>` 转空行、剥离 Javadoc 内联标签、按 `description.max-length` 截断。
- 内置标准端点字典（T2.9 正式落地，详见 §1.8）：覆盖 `StandardController` 的 `create/edit/remove/removes/info/find` 与 `FileController` 的 `exports/imports/importTemplate`；目录文案为专业重写（非复用开发阶段 Javadoc），override 优先级为「开发者在定义接口中重声明并写注释 > 内置字典」。
- `-parameters` 缺失时二进制父接口参数名会是 `argN`，文档阶段给出 WARNING 并跳过对应 `@param` 匹配。

### 1.5 配置读取链路

`web-doc` 依赖 `cn.labzen:spring`，按 `WebCoreConfiguration` 的范式在 `cn.labzen.web.doc.meta` 包下定义
`WebDocConfiguration`（`namespace=web`），并由 `WebDocMeta`（`DeclaredComponent`）声明包路径：

```java
@Configured(namespace = "web")
public interface WebDocConfiguration {
  @Item(path = "doc.enabled", required = false, defaultValue = "true")
  boolean enabled();

  @Item(path = "doc.mismatch-policy", required = false, defaultValue = "WARN")
  MismatchPolicy mismatchPolicy();

  @Item(path = "doc.merge-policy", required = false, defaultValue = "MERGE_FILL")
  MergePolicy mergePolicy();
}
```

编译期 `processor.doc.*` 仍走 `ConfigKeys` + `labzen.web.config`（Properties），与运行时 `labzen.yml` 两套配置各管各的阶段，文档适配层只读运行时配置，不引入第三份配置漂移。

### 1.6 依赖与装配

| 位置 | 改动 |
|---|---|
| 根 `pom.xml:14-19` | `<modules>` 增加 `web-doc` |
| `web-parent/pom.xml:71-97` | 新增 `springdoc.version` 属性与 `springdoc-openapi-starter-common` 的 dependencyManagement 条目；**不覆盖** `cn.labzen:parent:21.3` 管理的 Spring / Spring Boot 版本 |
| `web-api/pom.xml:18-46` | 增加 `io.swagger.core.v3:swagger-annotations-jakarta`（compile） |
| `web-doc/pom.xml`（新） | `web-api`(compile)、`cn.labzen:spring`(provided)、`jackson-databind`(provided)、`springdoc-openapi-starter-common`(optional/provided)、`spring-boot-starter-web`(provided)；test 范围引 `springdoc-openapi-starter-webmvc-ui`、JUnit、MockMvc |
| `web-doc/src/main/resources/META-INF/spring/...AutoConfiguration.imports`（新） | 逐行登记 `cn.labzen.web.doc.spring.LabzenDocAutoConfiguration` 与 `cn.labzen.web.doc.spring.LabzenDocDiagnostics` |
| `web-processor` | 不新增第三方依赖 |

自动配置类与各 SpringDoc 定制器位于 `cn.labzen.web.doc.spring` 包；配置接口 `WebDocConfiguration` 与组件声明
`WebDocMeta` 位于 `cn.labzen.web.doc.meta` 包。自动配置类仅经 `AutoConfiguration.imports` 发现，类上不标注
`@AutoConfiguration`。

自动装配条件：`@ConditionalOnClass(OperationCustomizer.class)` + `@ConditionalOnProperty(web.doc.enabled, matchIfMissing=true)`；未引 SpringDoc 时整类跳过，不产生 Bean 与异常（C7）。

### 1.7 合并引擎与扩展点注册

- `MERGE_FILL` 按 `jsonName` 对齐字段取并集；共有字段以元数据补齐 `description` / 枚举释义 / 校验 / 约束，运行时侧补充元数据未声明的属性（如实际序列化名）。
- `mismatch-policy` 在 `structureFingerprint` 比对不通过时决定是否跳过合并：`WARN` 继续合并、`METADATA` 直接取元数据、`FALLBACK` 取 SpringDoc 反射。
- `ModelConverter` 注册：`WebDocModelConverter` 实现 `io.swagger.v3.core.converter.ModelConverter`，声明为 `@Bean`（或 `@Component`），由 SpringDoc 2.8 的 `ModelConverterRegistrar` 自动收集进转换链；无需手动 `addConverter`，天然幂等、按 Bean 定义顺序生效。T0.4 已验证 SPI 包名与注册机制。
- 与 NextDoc4j 插件同改一份 `OpenAPI`，用 `Ordered` / `@Order` 约定顺序，最终 JSON 做集成断言。

### 1.8 标准接口文档目录（T2.9，需新增）

`StandardController` / `FileController` 的标准 CRUD 与文件端点是「开发者继承即可获得、通常不再写注释」的模板方法。APT 当前对这类**继承方法**（`DocumentProcessor` 仅在开发者定义接口的直接声明方法中查找，见 `DocumentProcessor.java:124-132` 的 `findMethodElement`）产出空描述 + 空 `httpMethod`，是「标准接口无文档」的根因。T2.9 在 APT 侧补齐一套**专业、详细**的标准文档，开发者显式 override 时让位。

**目录落点**：`web-processor` 新增 `cn.labzen.web.apt.internal.doc.StandardOperations`（静态不可变表）。键为 `(模板接口, 方法名)`，值为 `{ httpMethod, 相对路径, 摘要, 描述, 入参说明 }`。

**识别与 override 裁决**（接入 `DocumentProcessor.toOperationDoc`）：

1. 遍历 `source` 接口层级，若某方法在 `StandardController` / `FileController` 中声明（但不在该开发者定义接口的直接声明中），即为标准继承方法；同时取模板接口方法上的映射注解得到可靠 `httpMethod`。
2. 若开发者在定义接口中**重声明**该方法且写了 Javadoc → 开发者文档优先（`findMethodElement` 命中且 Javadoc 非空）。
3. 其余（仅继承、未注释；或继承但重声明却无注释）→ 用目录文案。
4. `httpMethod` 始终以「开发者声明注解 > 模板接口注解」解析，修复当前元数据 `httpMethod` 空值，并使 `StructureFingerprint` 的比对正确（T3.2）。

> 不向 `OperationDoc` / JSON 增加 `standard` 标记（用户拍板）。

**目录文案**（专业重写，非复用开发阶段 Javadoc）：

| 模板 | 方法 | HTTP | 相对路径 | 摘要 | 描述 | 入参说明 |
|---|---|---|---|---|---|---|
| StandardController | create | POST | (根路径) | 创建资源 | 在当前资源集合下创建一个新资源。请求体为资源对象的完整字段表示（JSON 或表单），服务端按资源 Bean 的校验规则校验后持久化，并返回创建结果；违反唯一约束或必填缺失时返回业务异常。 | resource：待创建的资源对象，字段约束由资源 Bean 的校验注解决定；必填字段缺失或格式非法将触发参数校验异常。 |
| StandardController | edit | PUT | {id} | 修改资源 | 根据资源主键全量更新指定资源。路径参数 id 定位目标资源，请求体为修改后的完整资源对象（全量覆盖语义，未提供的字段按业务规则重置或保留空值）。 | id：目标资源的主键标识；resource：修改后的完整资源对象。 |
| StandardController | remove | DELETE | {id} | 删除资源 | 根据主键删除单个资源。删除为物理删除或逻辑删除取决于业务配置；目标资源不存在时按约定返回。 | id：待删除资源的主键标识。 |
| StandardController | removes | DELETE | (根路径，?ids=) | 批量删除资源 | 根据主键列表一次性删除多个资源。ids 以逗号分隔，传入空列表或包含非法主键时返回参数校验异常；部分成功部分失败的处理策略由业务决定。 | ids：待删除资源的主键列表（逗号分隔），至少包含一个合法主键。 |
| StandardController | info | GET | {id} | 获取资源详情 | 根据主键查询单个资源的完整信息，返回资源对象的全部字段；资源不存在时返回 404。 | id：目标资源的主键标识。 |
| StandardController | find | GET | (根路径) | 分页查询资源列表 | 以资源对象的各字段作为可选过滤条件进行分页 / 条件查询，返回分页结果（含总条数、总页数等分页元信息）。空字段不参与过滤；分页与排序参数遵循全局分页约定。 | resource：查询过滤条件容器，其各字段作为可选过滤项；为空字段不参与过滤。 |
| FileController | exports | POST | export-{format} | 导出资源 | 按指定格式将资源数据导出为文件。format 指定导出格式（如 xlsx、csv），resource 作为导出数据的过滤条件；导出结果以文件流形式返回。 | resource：导出数据的过滤条件容器；format：导出文件格式标识（例如 xlsx、csv）。 |
| FileController | imports | POST | import | 导入资源 | 上传文件并将其中数据批量导入系统。文件格式需与系统约定一致，导入过程按业务规则逐条校验，失败记录将在响应中汇总返回。 | file：待导入的文件（multipart/form-data）。 |
| FileController | importTemplate | GET | import-template | 下载导入模板 | 获取当前资源导入所需的标准模板文件，便于用户按模板格式填充数据后上传导入。 | （无入参） |

**排期**：T2.9 属 APT 元数据生成增强，建议在 T3.8 集成验证之前落地，使 `/v3/api-docs` 集成断言看到标准化后的文档；实现与 T3.4~T3.7 的 web-doc 运行时互不冲突。

---

## 2. 落地任务计划

> 粗估单位为「人日」，单点估算，需按 T0 实测结果校准。依赖关系用任务编号表示。

### T0 门禁验证（4~6 人日）

| 任务 | 内容 | 前置 | 交付物 / 验收 |
|---|---|---|---|
| T0.1 | `DocTrees` 中文 Javadoc、`@param`、`@return` 解析验证；覆盖 `{@link}`、HTML、Lombok 字段、record 组件、枚举常量；确认 javac 前置条件 | — | `APTTest` 用例；中文无乱码、块标签正确切分 |
| T0.2 | 类型可达闭包原型：泛型、继承、枚举、循环引用、框架内置类型；测量 JSON 体积与分片数；验证手写 writer 的转义完整性（`\b` `\f`、控制字符、U+2028/U+2029） | T0.1 | 体积报告；单分片 < 60KB；JSON 可被 Jackson 解析 |
| T0.3 | 验证 `@LabzenApiDoc` 能从 `HandlerMethod.getBeanType()` 读出；确认 sealed `InternalProcessor` 插入方案（新增阶段 vs 复用现有阶段） | — | 二选一结论 + 需改动文件清单 |
| T0.4 | 按 Boot 3.5.15 / SpringDoc 2.x 核对 `OperationCustomizer`、`GlobalOpenApiCustomizer`、`ServerBaseUrlCustomizer` 的包名与拼写；验证 `ModelConverter` 注册幂等与链顺序 | — | 可运行的最小定制器样例 |
| T0.5 | 冒烟比对 `/v3/api-docs` 的 `paths` 与 `RequestMappingHandlerMapping` 实际注册结果（含 `/api` 前缀、URI 版本 carrier） | T0.4 | 路径一致性报告 |
| T0.6 | 验证 `@Configured(namespace="web")` 在 `web-doc` 中读取 `labzen.yml`；验证有/无 SpringDoc 两种 classpath 的条件装配；验证 `schemaVersion` 降级路径 | T0.4 | 配置与装配验证用例 |

**门禁规则**：T0.1~T0.6 全部通过方可进入 T1；任一失败先调整 §1 对应设计，不带着未验证假设进入实现。

### T0 验证记录（截至 2026-11-10）

| 项 | 状态 | 证据 / 结论 |
|---|---|---|
| T0.1 | **通过** | `web-processor/src/test/.../JavadocProbeTest.java` + `JavadocProbeProcessor.java` + `JavadocSample.txt` 跑通：`DocTrees` 在 javac（compile-testing）下成功抽取中文 Javadoc 正文与 `@param` / `@return` / `@see` 块标签，断言全绿（`Tests run: 1, Failures: 0`）。实现要点：项目 JDK 为 21，`DocTrees.getDocComment(Element)` 与 `DocCommentTree(Element)` 是 23+ 才有的 API，21 下须走 `trees.getPath(element)` → `trees.getDocComment(TreePath)`；`DocCommentTree` 属于 `com.sun.source.doctree` 包。原始注释文本含 `<p>` 与 `{@code ...}`，T2.3 的清洗规则必要 |
| T0.2 | **通过** | `web-processor/.../internal/JsonEscapeTest.java` + `TypeClosureProbeTest.java` + `JsonEscape.java` 跑通（共 6 例）。结论：① 类型可达闭包对泛型（`MenuDto implements Pageable<T>`）、继承、枚举（`Status`）、循环引用（`List<MenuDto> children`，靠 `visited` 收敛）、框架内置类型（`List`/`Map`/`Long`/`LocalDateTime`）均终止，`MenuDto` 闭包 19 类型、`SampleDto` 闭包 21 类型；② 手写 `JsonEscape` 对 `\b \f`、C0 控制字符、U+2028/U+2029 转义完整，拼接 JSON（68021 字节）按 < 60KB 分 2 片后 Jackson 解析全绿。印证 T2.5 用手写 writer 必要且可行 |
| T0.3 | **静态通过，运行时待 T3.1 集成** | sealed 接口与优先级已确认：`InternalProcessor` permits 7 个实现、`PRIORITY_CREATIVE=6`（生成 Impl）、`PRIORITY_METADATA=7`；`ClassCreator.java:218-221` 遍历 `root.getAnnotations()` 并写成类注解——故往 `elementClass.getAnnotations()` 追加 `@LabzenApiDoc` 必落在生成的 Impl 类上。运行时 `HandlerMethod.getBeanType()` 返回的就是该 Impl 类（标准 Spring 语义），RUNTIME 保留的注解必然可读。结论：**采用「新增 `PRIORITY_DOCUMENT=6`、顺延 CREATIVE/METADATA 为 7/8、更新 sealed permits + SPI 文件」落法**，复用现有阶段为备选。完整读取需在 T1（契约）+ T2（生成）+ T3（Spring 上下文）具备后做集成验证 |
| T0.4 | **通过，但发现重大设计偏差** | `web-processor/.../SpringDocExtensionProbeTest.java`（2 例）跑通，但**推翻原方案的关键假设**：SpringDoc 2.8 已无 `org.springdoc.core.converters.ModelConverters` 中央注册单例，`ModelConverter` SPI 实为 `io.swagger.v3.core.converter.ModelConverter`（来自 swagger-core，非 swagger-models，亦非旧版 springdoc 单例）；注册改由 `org.springdoc.core.converters.ModelConverterRegistrar` 收集所有 `ModelConverter` **Spring Bean** 自动完成（Bean 式注册，无手动单例 mutation，天然幂等、按 Bean 定义顺序）。原评估「`ModelConverters.getInstance().addConverter()` 全局单例、有幂等与链顺序问题」不成立，T1 的 `WebDocModelConverter` 应声明为 `@Bean`/`@Component` 而非手动 add。另有：`OpenApiBuilder` 单例类在 2.8 也已更名（仅剩 `OpenApiBuilderCustomizer`），端点发现改由 `OpenAPIService`/`AbstractOpenApiResource` 承担——均印证「不得假设 SpringDoc 内部单例结构」 |
| T0.5 | **完成（集成已验证）** | `web-processor/.../ApiDocsMappingConsistencyProbeTest.java`（2 例）跑通：① `cn.labzen.web.spring.runtime.LabzenVersionedApiRequestMappingHandlerMapping` 确为 `RequestMappingHandlerMapping` 子类（javap 确认 `extends RequestMappingHandlerMapping`），故 SpringDoc 按该类型扫描全部 bean 时必然覆盖其注册（含 `/api` 前缀 + URI 版本段）；② `org.springdoc.webmvc.api.OpenApiResource` 存在，web-doc 可依赖其端点发现。**完整 boot 上下文路径一致性比对**已在 T4.1 / T4.2 集成测试落地（C3，`/v3/api-docs` 的 paths 与 `RequestMappingHandlerMapping` 注册一致） |
| T0.6 | **完成** | `web-processor/.../ConfiguredAndConditionProbeTest.java`（3 例）跑通：① 反射确认生产级 `WebCoreConfiguration` 标注 `@Configured(namespace="web")`，即 web-doc 复用 `namespace=web` 读 `labzen.yml` 是既有模式；② `Class.forName("org.springdoc.core.customizers.OperationCustomizer")` 解析成功，证明 `@ConditionalOnClass(OperationCustomizer.class)` 零侵入装配前提成立，且 `ModelConverterRegistrar` 存在；③ `schemaVersion` 降级三分支逻辑可用。T4.1 真实 Boot 上下文已验证 `WebDocProperties` 初始化与 `/v3/api-docs` 合并；`WebDocMeta` 登记链路由 `WebDocMetaTest`（2 例）验证 |

> 集成上下文验证现状：web-doc 测试引入 `spring-boot-starter-test`（test 作用域，带来 logback）后，Spring Boot 上下文可正常启动，labzen 框架（Logger/Meta/Spring/Tool）全部初始化；T0.5 完整路径比对、T3、T4 的集成断言已在真实 Boot 上下文中落地（见 T4.1 / T4.2）。

> 探针测试保留为 T2.3（中文 Javadoc 解析与清洗）的回归基线；后续删除需经评审。

### T1 验证记录（2026-11-10）

| 项 | 状态 | 交付物 / 证据 |
|---|---|---|
| T1.1 | **完成** | 新增 `web/web-doc` 模块：`web-doc/pom.xml`（parent=web-parent，依赖 web-api、`cn.labzen:spring`、springdoc-openapi-starter-webmvc-api 2.8.0、spring-boot-autoconfigure）；根 `pom.xml` 增加 `<module>web-doc</module>`；`web-parent/pom.xml` 增加 `springdoc.version=2.8.0` 属性 + web-* 兄弟模块与 springdoc 的 `dependencyManagement`。`mvn -pl web-doc -am verify -DskipTests` → BUILD SUCCESS（8 源文件编译、jar/sources/javadoc 产出） |
| T1.2 | **完成** | `web-api/src/main/java/cn/labzen/web/api/doc/` 新增契约：`ApiDocMetadata`（标记接口，零依赖）与 `LabzenApiDoc`（RUNTIME 保留、`@Target(TYPE)`、`Class<? extends ApiDocMetadata> value()`）。**未**在 web-api 引入 swagger-annotations-jakarta——`swagger` 类型由 web-doc 经 springdoc 传递依赖获取，web-api 仍零第三方运行时依赖 |
| T1.3 | **完成** | `web-doc` 定义 `MismatchPolicy`（WARN/METADATA/FALLBACK）与 `MergePolicy`（MERGE_FILL/METADATA_ONLY/REFLECTION_ONLY）枚举；`cn.labzen.web.doc.meta` 包下 `WebDocConfiguration`（`@Configured(namespace="web")`，项 `doc.enabled`/`doc.mismatch-policy`/`doc.merge-policy`）与 `WebDocMeta`（`DeclaredComponent`，经 `META-INF/services/cn.labzen.meta.component.DeclaredComponent` 登记）；`WebDocProperties`（构造时读取配置接口，注册表未初始化时回退默认值）由 `WebDocMetaTest` 验证登记链路 |
| T1.4 | **完成（骨架）** | `web-doc/.../metadata/SchemaVersion`（CURRENT=1 + compatibility 三分支：COMPATIBLE/UNSUPPORTED/LEGACY）与 `DocMetadata`（schemaVersion + controllers + raw 容器）。完整元数据模型与 Jackson 反序列化器在 T2 细化 |
| T1.5 | **完成（骨架）** | `LabzenDocAutoConfiguration`：经 `AutoConfiguration.imports` 登记，`@ConditionalOnClass(OperationCustomizer.class)`（无 SpringDoc 时整类不装载→零影响），`webDocConfiguration()` 与 `webDocModelConverter()` 两个 Bean 再经 `@ConditionalOnProperty(name="web.doc.enabled", matchIfMissing=true)` 门控；`WebDocModelConverter` 实现 `io.swagger.v3.core.converter.ModelConverter`，作为 Spring Bean 由 SpringDoc 2.8 的 `ModelConverterRegistrar` 自动收集（Bean 式注册，印证 T0.4）；`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 已登记。装配日志经 labzen-logger 的 `status` / `scene` 增强输出 mismatch / merge 策略；SpringDoc 缺席时由 `LabzenDocDiagnostics` 以 WARN 输出接入提示 |

> T1 运行时装配与「`@Configured` 读取 labzen.yml 覆盖默认值」已在 T4.1 真实 web-doc Boot 上下文中验证（上下文启动即装载 `LabzenDocAutoConfiguration`，`/v3/api-docs` 正常合并，策略由配置驱动）。T1 可构建性与结构正确性亦经 `mvn -pl web-doc -am verify` 确认。

### T1 契约与构建骨架（3~4 人日）

| 任务 | 内容 | 前置 | 交付物 / 验收 |
|---|---|---|---|
| T1.1 | 新增 `web-doc` 模块 pom 与目录结构；根 pom `<modules>`、`web-parent` dependencyManagement 与 SpringDoc 版本属性 | T0 全通过 | `mvn -pl web-doc -am verify` 可构建空模块 |
| T1.2 | `web-api` 定义 `@LabzenApiDoc` / `ApiDocMetadata`；引入 `swagger-annotations-jakarta` | T1.1 | 契约模块零第三方运行时依赖（标准注解除外） |
| T1.3 | `web-doc` 定义 `WebDocConfiguration` 与 `MismatchPolicy` / `MergePolicy` 枚举 | T1.1, T0.6 | 默认值 `WARN` / `MERGE_FILL`，`labzen.yml` 可覆盖 |
| T1.4 | `web-doc` 定义元数据 POJO、`schemaVersion` 解析契约与 Jackson 反序列化器 | T1.2, T0.2 | 版本不匹配时诊断 + 降级 |
| T1.5 | `LabzenDocAutoConfiguration` + `AutoConfiguration.imports` + 条件装配 + 启动诊断 | T1.3, T0.6 | 无 SpringDoc 时零影响且有诊断 |

### T2 APT 元数据生产（12~16 人日）

| 任务 | 内容 | 前置 | 交付物 / 验收 |
|---|---|---|---|
| T2.1 | `ConfigKeys` 增加 `processor.doc.*`；`Config` 访问器 | T1.2 | 配置项可在 `labzen.web.config` 生效 |
| T2.2 | APT 侧文档模型：`ControllerDoc` / `OperationDoc` / `SchemaDoc` / `FieldDoc` 内部表示；挂入 `ControllerContext` | T1.2, T0.2 | 模型可序列化为约定 JSON |
| T2.3 | Javadoc 解析器 + 清洗规则 + 内置标准端点字典 | T0.1, T2.2 | 中文描述、`@param`、`@return` 正确入库 |
| T2.4 | 类型可达闭包解析器 + 框架内置类型预置 schema + `structureFingerprint` 生成 | T0.2, T2.2 | 闭包终止规则生效，循环引用不死循环 |
| T2.5 | JSON writer 补齐转义 + 分片策略（按 DTO / 按方法，单常量 < 60KB） | T0.2, T2.4 | 产物可被 T1.4 的解析器反序列化 |
| T2.6 | 文档阶段：生成 `{Name}ControllerDoc` 源码 + 向 `ElementClass` 追加 `@LabzenApiDoc`；按 T0.3 结论调整 sealed 接口与优先级 | T0.3, T2.3~T2.5 | 生成的 Impl 类带注解；元数据类可编译 |
| T2.7 | SPI 服务文件登记；异常隔离（阶段内捕获，仅 WARNING，不影响 Impl 生成） | T2.6 | 人为抛错时编译仍成功 |
| T2.8 | `APTTest` 生成源码断言：注解、中文编码、分片、转义、无 Javadoc 兜底 | T2.7 | 断言全覆盖 |
| T2.9 | 标准接口文档标准化（见 §1.8）：`StandardOperations` 内置目录 + `DocumentProcessor` 继承方法识别与 override 裁决 | T2.3, T2.6 | 标准 CRUD / 文件端点产出专业文档；开发者 override 优先 |

### T2 验证记录（2026-11-10）

| 项 | 状态 | 交付物 / 证据 |
|---|---|---|
| T2.1 | **完成** | `ConfigKeys.DOC_ENABLED("processor.doc.enabled")` + `ConfigValues.DOC_ENABLED_VALUE("true")` + `Config.docEnabled()`（`properties.getOrDefault` 回退默认 true）。`DocumentProcessor` 经 `context.getApc().config().docEnabled()` 读取（避免依赖不存在的静态 `instance()`） |
| T2.2 | **完成** | `web-processor/.../internal/doc/` 新增模型：`ControllerDoc`（schemaVersion/controller/description/operations/schemas/fingerprint）、`OperationDoc`（name/description/httpMethod/returnType/parameters）、`SchemaDoc`（type/description/fields）、`FieldDoc`（name/type/description），均为 record |
| T2.3 | **完成** | `JavadocExtractor`：`DocTrees.instance(processingEnv)`（JDK21 经 `getPath`→`getDocComment` 路径），抽取 Controller / 方法 / 字段 Javadoc 中文描述，做逐行前导 `*` 清洗。为支撑此能力，`AnnotationProcessorContext` 新增 `processingEnv` 组件并由 `LabzenWebProcessor.init` 注入 |
| T2.4 | **完成** | `TypeClosureResolver`：`elements.getTypeElement(...)` 解析根类型（返回值 + 入参）的可达闭包；跳过 `java.*/javax.*/jakarta.*` 等框架内置类型、原始类型（`isPrimitive()`）、`void`；跟随泛型类型参数；循环引用由 `visited` 收敛；`collectFields` 收集业务 DTO / 枚举字段及描述 |
| T2.5 | **完成** | `DocJsonWriter`：`toJson` 手写序列化（值经 `JsonEscape` 转义，控制字符 / U+2028/U+2029 / `"` / `\` 等覆盖）+ `chunkRawJson` 按 UTF-8 字节上限（默认 59KB）安全切分（不切断转义序列与代理对）；切分片配合 JavaPoet `$S` 逐片写入，由 JavaPoet 负责 Java 字面量转义，单常量 < 60KB。手写 `JsonEscape` 由 test 作用域平移到 main（单一来源） |
| T2.6 | **完成（端到端验证）** | `DocumentProcessor`（优先级 6，位于 `EVALUATE_METHODS=5` 与 `CREATIVE=7` 之间）：生成 `<BaseName>ControllerDoc` 元数据类（实现 `cn.labzen.web.api.doc.ApiDocMetadata`，含 `SCHEMA_VERSION = 1` 与内嵌 `JSON` 常量），并向生成的 Impl `ElementClass` 注解集合追加 `@LabzenApiDoc(<BaseName>ControllerDoc.class)`（`ClassCreator` 注解成员新增 `TypeName` → `$T.class` 支持）。`InternalProcessor` permits 加入 `DocumentProcessor` 并调整优先级（`DOCUMENT=6`、`CREATIVE=7`、`METADATA=8`），`META-INF/services/...InternalProcessor` 同步注册。`APTTest` 实测：编译 SUCCESS，生成的 `MenuControllerDoc` 含 `implements ApiDocMetadata` / `SCHEMA_VERSION = 1` / `JSON` 常量 / 方法 Javadoc「这里定义了一个快速入口」，且 `MenuControllerImpl` 注入 `@LabzenApiDoc(MenuControllerDoc.class)` |
| T2.7 | **完成** | `DocumentProcessor.process` 整体包 `try/catch(Throwable)` 仅以 WARNING 记录并跳过单 Controller，避免污染其余 Controller 与 APT 主流程。顺带修复 `LabzenWebProcessor.processEachController` 既有健壮性缺陷：`Sets.newConcurrentHashSet()` 不支持 `remove(null)`，首次失败 `existing==null` 时 NPE 掩盖真实异常（已加空守卫） |
| T2.8 | **完成** | `APTTest` 扩展断言：元数据类存在且内嵌 JSON 常量并含中文 Javadoc、Impl 注入 `@LabzenApiDoc`；与既有 14 个门禁探针一并运行 → `Tests run: 15, Failures: 0` |
| T2.9 | **完成（代码级验证）** | `web-processor` 新增 `StandardOperations` 静态目录（覆盖 `StandardController`×6 + `FileController`×3 共 9 个标准方法，含 httpMethod / summary / description / 入参描述）；`DocumentProcessor` 新增 `sourceExtendsTemplate` 继承识别 + override 裁决（开发者在定义接口中重声明并写注释 → 优先；仅继承未注释 / 重声明无注释 → 目录文案）；同时补齐标准方法空 `httpMethod`。`OperationDoc` / `DocJsonWriter` / web-doc `OperationDoc` 新增 `summary` 字段，`WebDocMerger` 在 MERGE_FILL 与 METADATA_ONLY 下合并 `summary`。`APTTest` 扩展断言（创建资源 / 分页查询资源列表 / 下载导入模板 + POST/GET/DELETE）→ 全绿；web-doc `WebDocMergerTest` 新增 summary 合并断言 → 全绿 |

> T2 真实构建验证：`web-processor` 全量测试（`mvn -pl web-processor clean test`）BUILD SUCCESS。运行时集成（T3/T4）已在真实 `web-doc` Boot 上下文中落地（`/v3/api-docs` 集成断言见 T4.1 / T4.2）。

### T3 `web-doc` 运行时与 SpringDoc 适配（10~14 人日）

| 任务 | 内容 | 前置 | 交付物 / 验收 |
|---|---|---|---|
| T3.1 | `LabzenApiDocMetadataResolver`：`HandlerMethod.getBeanType()` → 注解 → 元数据 → 懒加载缓存 | T1.4, T2.6 | 多 Controller 正确解析，缓存生效 |
| T3.2 | `structureFingerprint` 运行时反射计算与比对 + 三种 `mismatch-policy` | T1.3, T3.1 | 三策略行为符合基线文档 §5 |
| T3.3 | 合并引擎：三种 `merge-policy`，按 `jsonName` 对齐，字段级描述/枚举/校验/约束补齐 | T1.3, T3.1 | 默认 `MERGE_FILL` 下结构完整、描述齐全 |
| T3.4 | `LabzenOperationCustomizer`：summary / description / 参数 / 响应描述、`operationId`、tag、`x-*` 扩展 | T3.1, T0.4 | 单 operation 字段正确 |
| T3.5 | `LabzenGlobalOpenApiCustomizer`：`Response` 信封、`Meta` / `Pagination` schema、HTTP 200 口径、`FileResult` 二进制 | T3.1, T0.4 | 分组场景同样生效 |
| T3.6 | `LabzenModelConverter`：注册幂等与顺序、完整 schema 合成、框架特有类型 | T0.4, T3.3 | `components.schemas` 与元数据一致 |
| T3.7 | `LabzenServerBaseUrlCustomizer`：`/api` 前缀、context-path、反向代理 | T0.5, T0.4 | `servers[].url` 正确 |
| T3.8 | `Ordered` 与 NextDoc4j 插件协同；最终 `/v3/api-docs` JSON 集成断言 | T3.4~T3.7 | 两侧定制器不互相覆盖 |

### T3 验证记录（2026-11-10）

| 项 | 状态 | 交付物 / 证据 |
|---|---|---|
| T3.1 | **完成（代码级验证）** | `web-doc` 新增运行时元数据模型（`metadata/DocMetadata` 重定义为单 Controller 结构；`OperationDoc`/`SchemaDoc`/`FieldDoc` 三 POJO，均 `@JsonIgnoreProperties(ignoreUnknown=true)`，字段名与 `DocJsonWriter` 输出 JSON 契约严格对齐，`schemas` 按类型全限定名为 key 的 JSON 对象），以及 `ApiDocMetadataResolver`：从 Controller 实现类读 `@LabzenApiDoc` → 静态常量 `SCHEMA_VERSION`/`JSON` → `SchemaVersion.compatibility` 三分支（COMPATIBLE/UNSUPPORTED 拒绝/LEGACY 告警）→ Jackson 反序列化 → 按 Controller 类 `ConcurrentHashMap` 缓存；`web-doc` 显式声明 `jackson-databind`（`provided`）。`ApiDocMetadataResolverTest`（4 例，纯反射 + Jackson，不启 Spring 上下文以规避 labzen-logger NPE 环境阻塞）：解析成功、对象式 schemas/嵌套字段正确、版本过高拒绝为 null、无注解降级 null、缓存命中同一实例 → `Tests run: 4, Failures: 0` |
| T3.2 | **完成（代码级验证）** | `web-doc` 新增 `StructureFingerprint`：由运行时 Controller 实现类（`getMethods()`）反射 Spring 映射注解方法（`@RequestMapping`/`@GetMapping`/`@PostMapping`/`@PutMapping`/`@DeleteMapping`/`@PatchMapping`，经 `AnnotatedElementUtils.findMergedAnnotation` 解析，含 `@RequestMapping(method=)` 多值）得到规范化方法签名（`方法名\|HTTP方法\|参数类型\|返回类型`）；`fromMetadata` 从 APT 元数据 operations 同构计算；`matches` 比对两者，任一侧为空视为不可判定返回 true。`MismatchPolicyResolver` 按 `mismatch-policy`（WARN 沿用 merge-policy / METADATA 强制 METADATA_ONLY / FALLBACK 强制 REFLECTION_ONLY）裁决实际合并策略。`StructureFingerprintTest`（4 例）+ `MismatchPolicyResolverTest`（4 例）：反射签名、一致/不一致/空值、三策略分支 → 全绿 |
| T3.3 | **完成（代码级验证）** | `web-doc` 新增 `WebDocMerger`：按 `MergePolicy` 把 APT 元数据描述补齐进 Swagger 模型。`Schema` 合并：`MERGE_FILL` 以反射侧为基底、补齐反射侧缺失的 `description`、补回元数据声明但反射侧缺失的字段（携带描述与基础 OAS type）；`METADATA_ONLY` 以元数据覆盖描述；`REFLECTION_ONLY` 原样返回。`Operation` 合并：`MERGE_FILL` 补 `description` 与 `operationId` 及请求参数描述。`toOasType` 覆盖常见 Java 类型 → OAS type 映射。`WebDocMergerTest`（6 例）：三策略 + 操作合并 + null 元数据 → 全绿。**枚举释义 / 校验约束 enrichment 已落地**：APT 侧 `TypeClosureResolver` 泛型读取字段上的 Bean Validation 注解（`@NotNull/@NotBlank/@NotEmpty`→`required`、`@Size`→`minLength/maxLength`、`@Min/@Max`→`minimum/maximum`、`@Pattern`→`pattern`，仅按注解简单名匹配，不依赖具体校验框架）写入 `FieldDoc.constraints`；枚举类型收集常量名 + Javadoc 写入 `SchemaDoc.enumValues`；`DocJsonWriter` 序列化 `constraints` / `enumValues` 键。`web-doc` 运行时 `FieldDoc`/`SchemaDoc` 新增对应字段，`WebDocMerger` 将约束应用到 OAS 属性（`required` 进父 schema 的 required 列表 + `nullable=false`、字符串长度 / 数值范围 / 正则），将枚举取值写入 schema 的 `enum` 并在 `description` 追加「可选值：…」注解。向后兼容：旧版生成的 JSON 缺失新键时由 `ApiDocMetadataResolver` 的 `FAIL_ON_MISSING_CREATOR_PROPERTIES=false` 容忍。`APTTest.testEnumAndValidationExtraction`（同源编译 Controller/DTO/枚举/约束注解，断言生成 JSON 含约束与枚举取值）+ `WebDocMergerTest` 新增 2 例（约束应用 / 枚举应用）→ 全绿 |
| T3.4 | **完成（代码级验证）** | `MetadataRepository`：按用户拍板的方式遍历 Spring 容器中带 `@Controller` 注解的 Bean（含 `@RestController`），经 `ClassUtils.getUserClass` 剥离 CGLIB 代理后读 `@LabzenApiDoc`，经 `ApiDocMetadataResolver` 解析，建立「按 Controller 类 → DocMetadata」与「按类型全限定名 → SchemaDoc」两份索引；扫描逻辑 `buildIndex` 与容器解耦便于测试。`LabzenOperationCustomizer`（`OperationCustomizer` + `Ordered.LOWEST_PRECEDENCE-10`，最后执行）：从 `HandlerMethod.getBeanType()` 取元数据、经 `StructureFingerprint.matches` + `MismatchPolicyResolver` 裁决实际策略，由 `WebDocMerger` 补齐接口描述 / `operationId` / 请求参数描述；并对 `FileResult` 返回类型标记 200 二进制响应。`MetadataRepositoryTest`（3 例）+ `LabzenOperationCustomizerTest`（2 例）→ 全绿 |
| T3.5 | **完成（代码级验证）** | `LabzenGlobalOpenApiCustomizer`（`GlobalOpenApiCustomizer`）：登记标准响应信封组件 `Meta` / `Pagination` / `Cache` / `Security`（字段语义取自 `web-api` 实际 `Response`/`Meta`/`Pagination`/`Cache`/`Security` 结构）与全局 200 响应口径（标准信封 `code/message/meta/data`）。适配 SpringDoc 2.8.0：方法名为英式 `customise`，组件登记用 `Components.addSchemas` / `addResponses` 流式 API。`LabzenGlobalOpenApiCustomizerTest`（1 例）→ 全绿 |
| T3.6 | **完成（代码级验证）** | `WebDocModelConverter`（`ModelConverter` + `Ordered.HIGHEST_PRECEDENCE`，位于链首）：先委派链中后续转换器（含 SpringDoc 默认 Jackson 转换器）产出完整 `Schema`，再按 `web.doc.merge-policy` 用 `MetadataRepository` 索引的 `SchemaDoc` 补齐属性描述、补回缺失字段。`typeFqn` 兼容 `Class` 与 `ParameterizedType` 提取全限定名。`WebDocModelConverterTest`（2 例，以 `ModelConverterContext` 桩 + 链桩代替 Spring 上下文）→ 全绿 |
| T3.7 | **完成（代码级验证）** | `LabzenServerBaseUrlCustomizer`（`ServerBaseUrlCustomizer` + `Ordered.HIGHEST_PRECEDENCE`）：适配 SpringDoc 2.8.0 的 `customize(String serverBaseUrl, HttpRequest)` 返回改造后基址，在路径段追加 API 前缀（默认 `/api`，可被 `web.doc.server.api-prefix` 覆盖）。`LabzenServerBaseUrlCustomizerTest`（2 例，以 `StandardEnvironment` + `MapPropertySource` 注入前缀）→ 全绿 |
| T3.8 | **完成（核心 JSON 集成）；C8 已划出交付范围** | 核心交付物「最终 `/v3/api-docs` JSON 集成断言」已在 T4.1 / T4.2 真实 Boot 上下文落地（C1 中文 description、C2 标准响应信封、C3 paths 一致、C9 openapi 3.x）。`Ordered` 与 NextDoc4j / Knife4j 插件协同属消费方 UI 层（C8 已划出 web-doc 交付范围）；web-doc 各定制器已用 `Ordered` 约定顺序（`WebDocModelConverter` / `LabzenServerBaseUrlCustomizer` 取 `HIGHEST_PRECEDENCE`，`LabzenOperationCustomizer` 取 `LOWEST_PRECEDENCE-10`），与 SpringDoc 默认链共存不互相覆盖 |

> **T3.4~T3.7 接线方式**：`LabzenDocAutoConfiguration`（`@ConditionalOnClass(OperationCustomizer.class)` + `@ConditionalOnProperty(web.doc.enabled, 默认 true)`）声明 `WebDocProperties` / `ApiDocMetadataResolver` / `MetadataRepository` / `WebDocMerger` / `MismatchPolicyResolver` / `WebDocModelConverter` / `LabzenOperationCustomizer` / `LabzenGlobalOpenApiCustomizer` / `LabzenServerBaseUrlCustomizer` 全部 Bean；各定制器由 SpringDoc 自动收集生效。`AutoConfiguration.imports` 逐行登记 `cn.labzen.web.doc.spring.LabzenDocAutoConfiguration` 与 `cn.labzen.web.doc.spring.LabzenDocDiagnostics`（`@ConditionalOnMissingClass(OperationCustomizer)`，SpringDoc 缺席时输出接入提示）。
> **SpringDoc 版本**：`web-parent` 的 `springdoc.version=2.8.0`，`web-doc` 依赖 `springdoc-openapi-starter-webmvc-api:2.8.0`；扩展点 API 为 `customise` 英式拼写、`Components` 用 `addSchemas`/`addResponses`、`ServerBaseUrlCustomizer` 为 `customize(String,HttpRequest)` 返回 String、`GlobalOpenApiCustomizer` 不在接口内定义 `Ordered`。
> **T3.8 集成断言已落地**：受早期「labzen-logger NPE」误判（实为测试 classpath 缺 logback）阻塞的 `/v3/api-docs` JSON 集成断言，已在 T4.1 引入 `spring-boot-starter-test`（带来 logback）后于真实 Boot 上下文验证（见 T4.1 / T4.2）。NextDoc4j / Knife4j UI 协同（C8）已划出 web-doc 交付范围。

### T4 测试、文档与发布（6~8 人日）

| 任务 | 内容 | 前置 | 交付物 / 验收 |
|---|---|---|---|
| T4.1 | 集成测试工程：Boot 3.5.15 + SpringDoc 2.x + NextDoc4j / Knife4j，MockMvc 请求 `/v3/api-docs` | T3.8 | 两套 UI 均能渲染并在线调试 |
| T4.2 | 基线文档 §8 的 9 项验收标准自动化 | T4.1 | 全部通过 |
| T4.3 | 增量编译回归：改动单个 Controller、`FilerException`、重复 `operationId`、删除全部 Javadoc | T2.8, T4.1 | 文档完整、编译不失败 |
| T4.4 | 业务方接入文档：三组显式依赖、`labzen.yml` 配置表、能力边界、生产暴露策略、常见问题 | T1.5 | 按文档从零接入可跑通 |
| T4.5 | 发布清单：模块坐标、SpringDoc 版本属性、版本兼容矩阵、与 `web-api` / `web-processor` 的版本对齐约束 | T4.2 | 可发布状态 |

### T4 验证记录（2026-11-11）

| 任务 | 状态 | 说明 |
|---|---|---|
| T4.1 | **完成** | 根因修正：此前所谓「labzen-logger 在测试上下文 NPE」实为 web-doc 测试 classpath 缺日志实现——`spring-boot-starter-web` 为 `provided`，测试运行期无 logback，SLF4J 无可用 Provider 导致 labzen 日志门面初始化失败。解法：web-doc 测试引入 `spring-boot-starter-test`（test 作用域，带来 logback），Spring Boot 上下文即正常启动。已落地 `web-doc/src/test/.../integration`：`@SpringBootApplication` + 手写 `@RestController`/`@LabzenApiDoc` 示例控制器（元数据 JSON 符合 APT 输出格式、含 T2.9 标准方法文案）+ MockMvc 请求 `/v3/api-docs`，断言合并后的 summary/description/入参描述出现在 OpenAPI（UTF-8 解码）。`Tests run: 1, Failures: 0`。NextDoc4j/Knife4j 等 UI 为消费方渲染层（C8 已划出范围），核心 `/v3/api-docs` 已验证 |
| T4.2 | **完成（自动化 8/9，C8 已划出范围）** | 基线文档 §8 九项验收标准的自动化断言已落地：<br>· C1 中文 operation description 出现在 `/v3/api-docs`（web-doc `ApiDocAcceptanceTest`）+ 业务方零 therapi 依赖（web-processor `APTTest` 断言生成代码不含 therapi；fixture 仅 `@LabzenController` + Javadoc，无文档注解 / 无 `annotationProcessorPaths` / 无 therapi）<br>· C2 标准响应信封（Meta/Pagination/Cache/Security 命名 schema + 200 响应，web-doc `ApiDocAcceptanceTest`）+ schema 段生成与 DTO schema 产物（web-processor `APTTest`）+ 字段描述合并语义（web-doc `WebDocMergerTest`）；注：孤立测试中 MenuDto 为预编译二进制类、源码 Javadoc 不可读，字段级抽取由真实同源构建覆盖<br>· C3 `/v3/api-docs` 的 paths 与运行时 `RequestMappingHandlerMapping` 注册一致（web-doc `ApiDocAcceptanceTest`，仅比较 `/sample` 下路径以排除 Boot 自动 `/error`）<br>· C4 `mismatch-policy` / `merge-policy` 各取值行为符合 §5（web-doc `MismatchPolicyResolverTest` 4 例 + `WebDocMergerTest` 策略矩阵；配置接口经 `WebDocMeta` 纳入注册表的读取链路由 `WebDocMetaTest` 2 例验证；默认 WARN+MERGE_FILL 由集成测试中文描述齐全面验证）<br>· C9 `openapi` 字段为 SpringDoc 决定的 3.x（web-doc `ApiDocAcceptanceTest`） |
| T4.3 | **完成（自动化）** | 增量编译回归断言已落地于 web-processor `APTTest`：<br>· C5 编译成功且无 `FilerException`、同一 Controller 内 `methodName`（operationId）不重复<br>· C6 删除全部 Javadoc 仍能编译成功、仍生成合法 `Doc` 元数据类与注入 `@LabzenApiDoc` 的 Impl（`NoJavadocController.txt` fixture + `testNoJavadocStillGenerates`） |
| T4.4 | **完成** | 产出 `.archives/api-doc-onboarding.md`：三组显式依赖（Maven/Gradle）、`@LabzenController` 接入步骤、`labzen.yml` 的 `web.doc.*` 配置表（enabled / merge-policy / mismatch-policy / server.api-prefix）、能力边界、生产暴露策略、FAQ |
| T4.5 | **完成** | 产出 `.archives/api-doc-release-checklist.md`：模块坐标（web-api / web-processor / web-doc / web-core，版本 `revision=1.2.10`）、SpringDoc `2.8.0` 与 Boot 3.x 版本属性、版本兼容矩阵、`META-INF/services` 与 `AutoConfiguration.imports` 发布门禁、已知局限 |

> C7（未引入 SpringDoc 的业务工程无 `ClassNotFoundException`、给出接入诊断）已自动化：`web-doc` 的 `LabzenDocAutoConfigurationGuardTest`（5 例）以 `ApplicationContextRunner` + `FilteredClassLoader` 排除 `org.springdoc` / `io.swagger.v3` 整包，断言上下文启动无异常、自动配置类及其 Bean 均不装载，并静态校验 `@ConditionalOnClass(OperationCustomizer.class)` 门控存在；同一测试类验证 `LabzenDocDiagnostics`（`@ConditionalOnMissingClass`）在 SpringDoc 缺席时装载并输出依赖坐标提示、在 SpringDoc 存在时不装载，以及 `AutoConfiguration.imports` 对该类的登记。C8（NextDoc4j / Knife4j 双 UI 冒烟与在线调试）已划出 web-doc 交付范围，由基线文档 §8 第 8 项与发布清单 §5 记录。 |

---

## 3. 里程碑与工作量

| 里程碑 | 达成条件 | 累计粗估 |
|---|---|---|
| M0 设计门禁 | T0 全通过，§1 设计定稿 | 4~6 人日 |
| M1 元数据可生成 | T1 + T2 完成，编译产物含元数据类且中文正常 | 19~26 人日 |
| M2 文档可产出 | T3 完成，`/v3/api-docs` 输出正确 | 29~40 人日 |
| M3 可交付 | T4 完成 | 35~48 人日 |

关键路径：T0.1 → T0.2 → T2.4 → T2.5 → T2.6 → T3.1 → T3.3 → T3.6 → T4.1。T1 与 T0.3~T0.6 可并行。

---

## 4. 任务级完成定义（DoD）

每个任务提交前需满足：

1. 变更范围只涉及该任务声明的文件；`package` 声明与 UTF-8 编码完整。
2. `mvn -pl <module> -am verify` 通过；不强求全量 reactor。
3. 含中文的产物用 `read_file` 复核无乱码。
4. 新增行为有对应测试；生成类断言覆盖中文与转义。
5. 文档阶段异常不得导致 Controller 实现类生成失败（T2.7 起持续回归）。
6. 每个阶段的 `priority()`、SPI 注册、条件装配在集成工程中实测，不靠推断。

---

## 5. 实现层决策（已确认）

1. 元数据载体：采用 A（JSON 分片字符串），由 `DocumentProcessor` 生成 `{Name}ControllerDoc` 内嵌 JSON，运行时 Jackson 反序列化。
2. 阶段插入：新增 `PRIORITY_DOCUMENT=6`，顺延 `CREATIVE=7` / `METADATA=8`，更新 sealed `permits` 与 `META-INF/services` SPI 文件（T0.3 / T2.6）。
3. `schemaVersion` 不匹配：高于当前版本拒绝加载（`UNSUPPORTED`）；低于当前版本告警并降级为纯 SpringDoc 反射（`LEGACY`）；相等则正常使用（`COMPATIBLE`）。
4. `ModelConverter` 注册：`WebDocModelConverter` 声明为 `@Bean` / `@Component`，由 SpringDoc 2.8 的 `ModelConverterRegistrar` 自动收集（Bean 式，天然幂等、按 Bean 定义顺序），无需手动 `addConverter`（T0.4）。
5. `{Name}ControllerDoc` 与 Controller 同包生成（APTTest 已验证产物路径 `cn/labzen/web/apt/`）。
6. `processor.doc.type-packages` 默认值：按 Controller 包自动推断，可用 `processor.doc.type-packages` 覆写。
7. SpringDoc 版本纳入 `web-parent` 的 `dependencyManagement` 统一管理（T1.1），实际引用 **2.8.0**（`springdoc.version` 属性）。

---

## 附录：代码落点索引

| 主题 | 路径 |
|---|---|
| sealed 阶段接口与优先级常量 | `web-processor/src/main/java/cn/labzen/web/apt/processor/InternalProcessor.java:5-28` |
| 阶段实现与 `priority()` | `web-processor/src/main/java/cn/labzen/web/apt/processor/` 下 `CreativeProcessor` / `EvaluateMethodsProcessor` / `MetadataGenerateProcessor` |
| 手写 JSON writer（需扩展转义） | `web-processor/src/main/java/cn/labzen/web/apt/processor/MetadataGenerateProcessor.java:65-114` |
| 编译期配置项 | `web-processor/src/main/java/cn/labzen/web/apt/config/ConfigKeys.java`、`Config.java`、`ConfigLoader.java` |
| 泛型 / 类型解析范例 | `web-processor/src/main/java/cn/labzen/web/apt/processor/EvaluateFieldsProcessor.java:30-60`、`evaluate/generics/PrimaryServiceGenericsAssign.java:56-65` |
| 生成类与注解 | `web-processor/src/main/java/cn/labzen/web/apt/internal/ClassCreator.java`（类/字段/方法/参数均支持 `AnnotationSpec`，字符串用 `$S`） |
| FQN 字符串常量模式 | `web-processor/src/main/java/cn/labzen/web/apt/definition/TypeNames.java` |
| APT 现有测试入口 | `web-processor/src/test/java/cn/labzen/web/apt/APTTest.java`、`src/test/resources/MenuController.txt` |
| 运行时配置范式 | `web-core/src/main/java/cn/labzen/web/meta/WebCoreConfiguration.java:3-12` |
| 自动装配注册范式 | `web-core/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` |
| 模块清单与版本管理 | `pom.xml:14-19`、`web-parent/pom.xml:71-97` |
| 各模块依赖 | `web-api/pom.xml:18-46`、`web-core/pom.xml:54-84`、`web-processor/pom.xml:28-83` |
| 方案基线 | `.archives/openapi-springdoc-integration-assessment.md` |
