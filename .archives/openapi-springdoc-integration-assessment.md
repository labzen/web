# API 文档方案评估：APT 元数据 + `web-doc` 运行时适配

> 文档性质：方案评估与架构设计（结论、边界、风险与决策清单，不含实现代码变更）
> 评估日期：2026-11-10
> 关联文档：`openapi-apt-generation-assessment.md` 为「APT 产出静态 OpenAPI JSON」路线的并列评估。

## 0. 结论摘要

**方案可行，且是当前最贴合本项目的形态。** APT 阶段顺着 Controller 接口把 DTO 的字段名、类型、泛型、校验注解、枚举、Jackson 命名、Javadoc 描述与完整 schema 结构一并解析，固化到生成的类中；运行时由业务方显式引入的独立模块 `web-doc` 取出，注入 SpringDoc 的 OpenAPI 结果。

三个决定性优势：

1. **零业务方构建配置**。元数据由 `web` 库在自身编译期生成并随 jar 发布，业务方不需要 `therapi-runtime-javadoc`、不需要 `annotationProcessorPaths`、不需要在 DTO 或 Controller 上写任何注解。
2. **运行时发现零成本**。`OperationCustomizer` 拿到的 `HandlerMethod.getBeanType()` 正是 APT 生成的 `XxxControllerImpl`，元数据挂在这个类上即可直接取用，不需要 classpath 扫描、不需要索引文件、不需要跨模块聚合。
3. **增量编译天然一致**。每个 Controller 一份独立元数据类，与 Impl 类同生同灭，不存在「聚合文件在增量编译中只含本轮类型」的问题。

### 已定决策

| 决策 | 落地方式 |
|---|---|
| 独立模块，命名为 `web-doc` | 元数据契约的运行时消费、一致性校验、SpringDoc 适配均在此模块；对 SpringDoc 采用 `optional` 依赖 + `@ConditionalOnClass` 条件装配 |
| 不使用 therapi，采用 APT 解析 | 元数据的生产落在 `web-processor` 新增阶段；`web-doc` 只读框架自身编译期固化的数据 |
| Spring 版本以 `cn.labzen:parent` 为基准 | `web-parent/pom.xml:6-11` 继承 `cn.labzen:parent:21.3`，其 `labzen-bom:2.3` 声明 `bom.spring.boot=3.5.15`；`web-doc` 不自行声明 Spring 版本 |
| `web-doc` 由业务方显式引用 | `web-core` 不承担文档职责、不传递该模块；业务方按接入清单显式引入 |
| 元数据固化完整 schema 结构 | 元数据是文档 schema 的主数据源，与 SpringDoc 运行时反射结果按 `merge-policy` 合成（默认合并补缺）；反射结果同时用于一致性校验与策略回退 |
| 一致性策略由 `labzen.yml` 配置 | `web.doc.metadata.mismatch-policy` 与 `web.doc.metadata.merge-policy`，按现有 `@Configured` 风格读取 |
| `mismatch-policy` 默认 `WARN` | 结构指纹不一致时仅记录诊断，不改变合并行为 |
| schema 重合处理可配置 | `merge-policy` 默认 `MERGE_FILL`（合并补缺），另有 `OVERWRITE` / `REFLECT_FIRST` |
| 运行时适配绑定 SpringDoc | `OperationCustomizer` / `OpenApiCustomizer` / `GlobalOpenApiCustomizer` 由 springdoc 定义；本方案不提供脱离 SpringDoc 的独立文档端点 |

**两个必须写清的边界：**

- **依赖归属**：`io.swagger.v3.oas.annotations.*` 来自 `io.swagger.core.v3:swagger-annotations-jakarta`，是 Swagger Core 的独立注解 jar，不在 springdoc 中；springdoc 传递依赖它。而 `OperationCustomizer` / `OpenApiCustomizer` 等定制器接口由 springdoc 定义，所以**运行时适配层确实绑定 springdoc**（详见 §4.1）。
- **能力边界**：APT 独有的是 Javadoc 文本、SOURCE 保留注解与编译期可见的完整类型结构；运行时独有的是 Jackson 的实际序列化行为（命名策略、mix-in、自定义序列化器、`@JsonView`）。完整 schema 由元数据提供，与运行时反射结果按 `merge-policy` 合成，偏差按 `mismatch-policy` 处置，两项均在 `labzen.yml` 配置（§5）。

---

## 1. 可行性：APT 能拿到什么

`web-processor` 已具备 `TypeMirror` / `DeclaredType` / `Types.directSupertypes` / `Types.asMemberOf` 的使用范例（`EvaluateFieldsProcessor.java:32-37`、`PrimaryServiceGenericsAssign.java:56-65`、`EvaluateMethodsProcessor.java:122-131`），JSR 269 的 `Elements.getAllMembers`、`getDocComment`、`getAnnotationMirrors`、`getRecordComponents`、`ElementKind.ENUM_CONSTANT` 覆盖本需求所需信息。

| 信息 | 同轮源码 DTO | 依赖 jar 中的 DTO | SpringDoc 运行时反射 |
|---|---|---|---|
| 字段名、字段类型、继承关系 | ✔ | ✔ | ✔ |
| **字段 / 类 / 枚举常量的 Javadoc 中文描述** | ✔ | ✘ | ✘ |
| 泛型实参 | ✔ `Types.asMemberOf` | ✔ Signature 属性 | ✔ `ResolvableType` |
| Bean Validation 注解 | ✔ | ✔（RUNTIME） | ✔ |
| `@JsonProperty` / `@JsonIgnore` / `@JsonNaming` | ✔ | ✔ | ✔ |
| 枚举常量与中文释义 | ✔ | 常量 ✔ / 释义 ✘ | 常量 ✔ |
| record 组件 | ✔ | ✔ | ✔ |
| `@Retention(SOURCE)` 注解语义（`@Caching` 等） | ✔ | ✘ | ✘ |
| Lombok 生成 getter 上的注解 | ✘ | ✔ | ✔ |
| Jackson 命名策略、mix-in、自定义序列化器、`@JsonView` 运行时效果 | ✘ | ✘ | ✔ |
| `ObjectMapper` 模块注册结果 | ✘ | ✘ | ✔ |

职责划分：

- **元数据（主数据源）**：完整 schema 结构、字段/参数/方法/类的中文描述、SOURCE 注解语义、枚举中文释义、内置标准端点描述。
- **SpringDoc 运行时反射（校验与回退）**：Jackson 实际序列化结果、`$ref` 与组合关系的运行时视图、分组与端点扫描。
- **偏差处理**：重合字段按 `merge-policy` 合并（默认合并补缺）；结构指纹不一致按 `mismatch-policy` 处置（默认 `WARN`）。两项均由 `labzen.yml` 配置（§5）。

能力缺口与对策：依赖 jar 中 DTO 的 Javadoc 不可读；`StandardController` 等内置接口位于 `web-api` jar，其方法注释同样不可读。对策是框架内置一份标准端点描述字典，并约定业务 DTO 与 Controller 同模块编译；跨模块 DTO 的结构信息可读、中文描述需由业务方在该模块自行编译元数据或接受降级。

---

## 2. 架构设计

### 2.1 模块划分

| 模块 | 职责 | 依赖边界 |
|---|---|---|
| `web-api` | 元数据契约：`@LabzenApiDoc`（RUNTIME / TYPE）、`ApiDocMetadata` 接口、元数据模型（`ControllerDoc` / `OperationDoc` / `SchemaDoc` / `FieldDoc`） | 零第三方依赖；业务方必然依赖此模块，生成代码因此始终可编译 |
| `web-processor` | 新增阶段：类型可达闭包计算、Javadoc 与注解解析、完整 schema 建模、生成 `{Name}ControllerDoc`、在 Impl 类上写 `@LabzenApiDoc` | 沿用现有 JavaPoet + `TypeNames` FQN 字符串常量模式，不新增编译期依赖 |
| `web-doc`（新模块） | 运行时读取元数据、完整 schema 应用、一致性校验、SpringDoc 适配 | 普通依赖 `web-api`；对 `springdoc-openapi-starter-common` 用 `optional=true`；不依赖 `web-core`，运行时配置走 `labzen.yml` |
| `web-core` | 不承担文档职责，不传递 `web-doc` | 依赖方向单一：`web-api` ← `web-doc` |
| 业务方 | 显式引入 `web-doc` + SpringDoc + UI starter（清单见 §4.2） | 三条依赖均为业务方 pom 中的显式声明 |

`web-api` 以 compile scope 引用 `io.swagger.core.v3:swagger-annotations-jakarta`。该依赖提供标准注解，供业务方按需补充与框架组合注解使用；元数据链路使用框架自定义注解，不依赖标准注解。

`web-doc` 的 SpringDoc 适配类标注 `@ConditionalOnClass` + `@ConditionalOnProperty`，注册进 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`。未引入 SpringDoc 的业务工程：适配类不加载，行为零变化。

### 2.2 元数据的存放形态

两种存放形态各取其长：

- 生成**独立元数据类** `{Name}ControllerDoc implements ApiDocMetadata`：可自由分片（多个静态常量 / 方法），避开 class 文件 `CONSTANT_Utf8` 的 65535 字节上限；Impl 类不膨胀；每 Controller 一份，增量编译幂等。
- 在 **Controller 实现类上只放一个轻量 RUNTIME 注解** `@LabzenApiDoc({Name}ControllerDoc.class)`：把元数据类与 handler 关联起来。

运行时读取链路：

```
OperationCustomizer.customize(Operation, HandlerMethod)
  → HandlerMethod.getBeanType().getAnnotation(LabzenApiDoc.class)
  → annotation.metadata() 拿到 Class<? extends ApiDocMetadata>
  → 懒加载实例化，取得该 Controller 的元数据
  → 按 operationId / 方法签名匹配 OperationDoc，注入描述与扩展
```

**无需 classpath 扫描、无需索引资源、无需聚合**。SpringDoc 遍历的 handler 类与元数据挂载点是同一个类，天然对齐；多模块场景下每个模块各带各的元数据类，互不干扰。

其它两种形态的取舍：元数据全部塞进 Impl 类的静态常量或 `String[]` 注解成员会让生成类膨胀且受常量池限制；生成 `META-INF/labzen/*.json` 资源（现有 `{Name}.meta.json` 范式）虽无常量池限制，但需要 `classpath*:` 扫描与聚合，增量编译下仍要每 Controller 一个文件。

### 2.3 类型可达闭包计算

从 Controller 方法的参数类型与返回类型出发，递归展开到 DTO：

- 起点：`ElementMethod` 的参数 `TypeMirror`、返回 `TypeMirror`；`Result` / `Response` 信封取其 `data` 泛型实参作为实际业务类型。
- 递归项：字段类型、泛型实参、父类与接口、枚举常量、集合 / 数组元素、record 组件。
- 终止条件：基础类型、`String` / 时间类型 / JDK 常用类型、框架内置类型、包白名单 / 黑名单、最大深度、`visited` 集合（按「类型 FQN + 泛型实参」去重防循环引用）。
- 编译期配置（沿用 `labzen.web.config`）：`processor.doc.enabled`、`processor.doc.type-packages`、`processor.doc.exclude-types`、`processor.doc.max-depth`、`processor.doc.description.max-length`。
- Javadoc 解析用 JDK 21 自带 `DocTrees` + `DocCommentTree` 结构化取首句、正文、`@param` / `@return` 块标签；`Elements.getDocComment` 作为降级。`{@link}` / `{@code}` / HTML 标签按规则清洗，长文本按配置截断。

生成阶段挂在现有 SPI 流水线。`InternalProcessor` 是 sealed 接口，且 `PRIORITY_CREATIVE=6` 负责生成 Impl 源码，因此文档阶段必须排在 CREATIVE 之前：新增 `PRIORITY_DOCUMENT=6`，把 `PRIORITY_CREATIVE` / `PRIORITY_METADATA` 顺延为 7 / 8，同步更新 sealed `permits` 列表与 SPI 服务文件；现有 `priority()` 返回常量，改常量值即自动生效。`@SupportedAnnotationTypes` 声明保持不变，因此不会干扰同轮的 Lombok / MapStruct 处理器。生成异常在阶段内消化，仅报 WARNING，不影响 Controller 实现类的生成。

---

## 3. 元数据结构

元数据固化**完整 schema 结构**，包含 `components.schemas` 所需的全部信息：

```
ApiDocMetadata
├── controller : { fqcn, javadoc首句, javadoc正文, tag, deprecated }
├── operations[] : {
│     signature, httpMethod, path, operationId,
│     summary, description, paramDescriptions[], returnDescription,
│     requestBodySchemaRef, responseDataSchemaRef,
│     deprecated, extensions (x-* 承载 @Caching/@Crypto/@Monitor/@Threshold)
│   }
└── schemas : {
      [typeFqn] : {
        kind (CLASS/RECORD/ENUM), description,
        genericArguments[], superType, interfaces[],
        fields[] : {
          name, jsonName, typeName, typeArguments[], required,
          description (Javadoc), enumValues[{ value, label }],
          validations[{ type, attributes }],
          jacksonAnnotations[], constraints (nullable/readOnly/format/example)
        },
        structureFingerprint
      }
    }
```

`structureFingerprint` 是字段名 + 类型 + 注解的规范化摘要，用于一致性校验（§5）。元数据只以字符串承载类型名，不做 `Class.forName`，避免类加载时序问题。

`LabzenModelConverter` 按 `merge-policy` 把 `schemas` 与 SpringDoc 反射结果合成为 `components.schemas`（默认 `MERGE_FILL` 合并补缺）；`operations` 中的 `requestBodySchemaRef` / `responseDataSchemaRef` 指向这些 schema；SpringDoc 反射结果同时作为校验输入与按 `mismatch-policy` 回退的数据源。

---

## 4. `web-doc` 的运行时适配

| 组件 | SpringDoc 扩展点 | 职责 |
|---|---|---|
| `LabzenOperationCustomizer` | `OperationCustomizer` | 按 `HandlerMethod` 取元数据，注入 `summary` / `description` / 参数描述 / 响应描述；稳定 `operationId` 与 tag；SOURCE 注解语义写入 `x-*` |
| `LabzenGlobalOpenApiCustomizer` | `GlobalOpenApiCustomizer` | 把各操作的 `200` 响应包成 `Response(code, message, meta, data)` 信封；注入 `Response` / `Meta` / `Pagination` schema；统一 HTTP 200 口径；`FileResult` 输出二进制 |
| `LabzenModelConverter` | swagger-core `ModelConverter` | 按 `merge-policy` 合并元数据完整 schema 与 SpringDoc 反射结果（默认 `MERGE_FILL` 合并补缺）；处理自有 `Pageable` / `StandardUploadedFile` / `Result`；指纹不一致按 `mismatch-policy` 处置 |
| `LabzenServerBaseUrlCustomizer` | `ServerBaseUrlCustomizer` | 修正 `servers[].url`，覆盖全局 `/api` 前缀、context-path、反向代理 |

`GlobalOpenApiCustomizer` 用于覆盖 `GroupedOpenApi` 分组场景（普通 `OpenApiCustomizer` 只作用于默认 OpenAPI）。SpringDoc 2.x 中 `OpenApiCustomiser` / `OpenApiCustomizer` 两种拼写并存，具体 API 以基准版本实测为准。

配置单一真相：适配层只读运行时配置（`labzen.yml` 中的 `web.core.*` / `web.doc.*`），不读编译期 `labzen.web.config`，因此文档与真实运行时行为同源。`WebCoreConfiguration.java:22-32` 记录的编译期/运行时双份配置漂移问题不会在文档侧引入第三份配置。

配套建议：`springdoc.override-with-generic-response=false`，避免 SpringDoc 追加与 HTTP 恒 200 口径冲突的 4xx/5xx 响应。

### 4.1 依赖归属：注解与扩展点分别在哪个 jar

| 类型 | 所属 artifact | 说明 |
|---|---|---|
| `@Operation` / `@Parameter` / `@Schema` / `@Tag` | `io.swagger.core.v3:swagger-annotations-jakarta` | Swagger Core 的独立注解 jar，只含注解定义，无扫描器、无 Spring 依赖、体积极小 |
| `io.swagger.v3.oas.models.*`（`OpenAPI` / `Schema` / `Operation`） | `io.swagger.core.v3:swagger-models-jakarta` | Swagger Core 的 OpenAPI 模型对象 |
| `io.swagger.v3.core.converter.ModelConverter` | `io.swagger.core.v3:swagger-core-jakarta` | swagger-core 的 schema 转换扩展点 |
| `OperationCustomizer` / `OpenApiCustomizer` / `GlobalOpenApiCustomizer` / `ServerBaseUrlCustomizer` | `org.springdoc:springdoc-openapi-starter-common` | **springdoc 定义**的接口，负责把 Spring MVC 映射扫描成 OpenAPI 文档 |
| `/v3/api-docs` 端点、`GroupedOpenApi` | springdoc starter | 文档产出的运行时入口 |

由此分层：

- **元数据生产与读取不依赖 springdoc**：`@LabzenApiDoc` 与 `ApiDocMetadata` 定义在 `web-api`，生成与读取都在框架内完成。
- **运行时适配层绑定 springdoc**：上表第 4 行的定制器接口由 springdoc 定义，`web-doc` 的四个适配器必须实现它们。
- **理论上可脱离 springdoc 的另一条路**：用 `swagger-models` 自行组装 `OpenAPI` 对象并暴露端点。该路径不需要 springdoc，但需要自行收集运行时映射、决定规范版本、并让 UI 指向自定义端点；NextDoc4j 与 Knife4j 的常规接入都以 `/v3/api-docs` 为入口，规范版本也由 springdoc 决定。**本方案不采用该路径**，运行时适配绑定 springdoc。

### 4.2 业务方接入清单

`web-doc` 由业务方显式引入，pom 需声明三组依赖：

1. `cn.labzen:web-doc`（框架文档模块）。
2. `org.springdoc:springdoc-openapi-starter-webmvc-ui`（或 `webmvc-api` + 独立 UI）。**NextDoc4j 不传递该依赖**：其官方快速开始明确要求宿主显式声明（Boot 3.5.x + SpringDoc 2.x 示例为 `2.9.1`）；Knife4j 的 `knife4j-openapi3-jakarta-spring-boot-starter` 则基于 springdoc 传递引入。
3. UI starter：`top.nextdoc4j:nextdoc4j-spring-boot-starter`（NextDoc4j）或 Knife4j starter。

`web-doc` 对 springdoc 是 `optional` 编译依赖，运行时 jar 由上述第 2 项提供；`@ConditionalOnClass` 据此装配四个适配器。

接入后业务方无需：therapi 依赖、`annotationProcessorPaths`、任何文档注解、DTO 上的 `@Schema`、构建插件。

### 4.3 与 NextDoc4j / Knife4j 的关系

两者都消费 `/v3/api-docs`，对 SpringDoc 文档流的修正同时生效。核心适配不绑定任何 UI 的私有 API。NextDoc4j 的 YAML 动态配置与插件（`nextdoc4j.enabled`、`nextdoc4j.plugin.security.enabled`、`NextDoc4jPathExcluder`、认证展示 / 枚举展示 / Sa-Token 权限码插件）适合表达 security scheme、品牌与功能开关；统一响应信封与路径前缀需要 Java 定制器。两侧定制器修改同一份 `OpenAPI`，需用 `Ordered` 约定顺序并对最终 JSON 做集成断言。

---

## 5. 一致性保障与 `labzen.yml` 配置

编译期固化的完整 schema 与运行时 DTO 类可能产生偏差（DTO 所在模块单独重编译、jar 版本替换、Jackson 运行时行为与源码命名策略不一致）。`web-doc` 分两个维度处理，均由 `labzen.yml` 配置：

| 维度 | 配置项 | 默认值 | 作用 |
|---|---|---|---|
| 重合时的字段级合并 | `web.doc.metadata.merge-policy` | `MERGE_FILL` | 元数据 schema 与 SpringDoc 反射 schema 同时存在时，如何合成最终 schema |
| 结构指纹不一致时的整体处置 | `web.doc.metadata.mismatch-policy` | `WARN` | `structureFingerprint` 比对不通过时，是否改变合并路径 |

### 合并流程

1. 每个 `SchemaDoc` 携带 `structureFingerprint`；`web-doc` 首次使用时反射计算运行时指纹并比对。
2. 指纹一致，或 `mismatch-policy=WARN`：按 `merge-policy` 合成 schema。
3. `mismatch-policy=METADATA`：跳过合并，该 DTO 直接以编译期完整 schema 为准。
4. `mismatch-policy=FALLBACK`：跳过合并，该 DTO 直接使用 SpringDoc 反射结果，元数据仅提供中文描述。

### 配置项

按项目现有 `@Configured` 风格定义（参照 `WebCoreConfiguration.java:11-12` 的 `@Configured(namespace = "web")`）：

```yaml
web:
  doc:
    enabled: true
    metadata:
      mismatch-policy: WARN        # WARN | METADATA | FALLBACK
      merge-policy: MERGE_FILL     # MERGE_FILL | OVERWRITE | REFLECT_FIRST
    schema:
      enum-description: true
      extension-properties: true
```

| `mismatch-policy` | 行为 |
|---|---|
| `WARN`（默认） | 仅记录诊断，不改变合并行为，继续按 `merge-policy` 处理 |
| `METADATA` | 指纹不一致时，该 DTO 强制以编译期完整 schema 为准 |
| `FALLBACK` | 指纹不一致时，该 DTO 降级为 SpringDoc 运行时反射结果，元数据只提供中文描述 |

| `merge-policy` | 行为 |
|---|---|
| `MERGE_FILL`（默认，合并补缺） | 按 `jsonName` 对齐字段取并集：元数据独有的字段加入；运行时独有的字段保留；共有字段以元数据补齐描述、枚举释义、校验与约束，运行时侧补充元数据未声明的运行时属性（如实际序列化名） |
| `OVERWRITE` | 以元数据为准，丢弃运行时 schema 中与元数据不一致的部分 |
| `REFLECT_FIRST` | 以 SpringDoc 反射结果为准，元数据只补齐描述类信息 |

`WARN` + `MERGE_FILL` 的默认组合下，文档结构完整、中文描述齐全，运行时差异以诊断日志呈现而不阻断文档生成。

其余 `web.doc.*` 配置项（启用开关、tag 生成、公开路径、信封包装）同样落在 `labzen.yml`，由 `web-doc` 自行声明配置接口，不反向依赖 `web-core`。

---

## 6. 版本基准

| 依据 | 值 |
|---|---|
| `web-parent/pom.xml:6-11` 的父 POM | `cn.labzen:parent:21.3` |
| `cn.labzen:parent:21.3` 导入的 BOM | `cn.labzen:labzen-bom:2.3` |
| `labzen-bom:2.3` 的 `bom.spring.boot` | `3.5.15` |
| `cn.labzen:parent:21.3` 的 `plugin.spring.boot.version` | `3.5.15` |
| 各模块 `spring-boot-starter-web` | `provided`，版本由上述 BOM 管理 |
| 对应 SpringDoc 主版本 | 2.x（Boot 3.5.x 线；NextDoc4j 1.5.x 快速开始示例为 `2.9.1`） |

`web-parent/pom.xml:76` 的 `labzen.spring.version=1.2.3` 指向 `cn.labzen:spring` 自有库，不是 Spring Framework 版本。`web-doc` 的 pom 沿用 `web-parent`，Spring 与 Spring Boot 版本不自行声明；SpringDoc 版本在 `web-parent` 的 `dependencyManagement` 中统一管理，`web-doc` 内以 `optional` / `provided` 引用。

---

## 7. 风险清单

| 编号 | 风险 | 等级 | 缓解 |
|---|---|---|---|
| R1 | 依赖 jar 中 DTO / 内置接口的 Javadoc 不可读，描述缺失 | 高 | 框架内置标准端点描述字典；业务 DTO 与 Controller 同模块编译；明确的降级与诊断 |
| R2 | Jackson 运行时命名、mix-in、自定义序列化器编译期不可复现 | 高 | 默认 `MERGE_FILL` 合并补缺 + `WARN` 记录诊断；差异显著时可配置 `OVERWRITE` / `REFLECT_FIRST` / `FALLBACK` |
| R3 | 类型可达闭包过大，生成类数量与体积失控 | 高 | 包白名单 / 类型黑名单 / 深度上限 / `visited` 去重 |
| R4 | 元数据与运行时 DTO 漂移 | 中高 | `structureFingerprint` 比对 + `mismatch-policy` / `merge-policy` 两项可配置策略 |
| R5 | 单个字符串常量超过 class 文件 65535 字节 UTF-8 上限 | 中 | 独立元数据类分片，按 DTO / 按方法切分常量 |
| R6 | 中文 Javadoc 的转义与编码 | 中低 | P0 中文用例 + 生成源码断言（JavaPoet `$S` 处理字符串转义） |
| R7 | 生成阶段异常连带影响 Controller 实现类生成 | 中低 | 阶段内捕获，仅 WARNING |
| R8 | Lombok 生成 getter 上的注解、getter 级 Javadoc 不可读 | 中 | 约定描述写在字段上；记录能力边界 |
| R9 | SpringDoc 2.x 定制器类名拼写 / 包路径与 `GlobalOpenApiCustomizer` 可用性 | 中 | P0 按基准版本核对 API |
| R10 | 业务方漏引 springdoc（NextDoc4j 不传递），定制器不装配且无提示 | 中高 | 接入清单文档化；`web-doc` 启动时检测并给出明确诊断 |
| R11 | 元数据类数量带来启动期加载成本 | 低 | 按 handler 懒加载并缓存 |
| R12 | NextDoc4j 插件与 `web-doc` 定制器互相覆盖 | 中 | `Ordered` 约定 + 最终 JSON 集成断言 |
| R13 | `springdoc.override-with-generic-response` 与 HTTP 恒 200 口径冲突 | 中 | 配置关闭 + `LabzenGlobalOpenApiCustomizer` 清理 |
| R14 | 自定义 `RequestMappingHandlerMapping` + `addPathPrefix` 影响 SpringDoc 路径推导 | 中高 | P0 冒烟比对 `paths` 与实际注册结果 |
| R15 | 生产环境 `/v3/api-docs` 与 `/doc.html` 暴露 | 中 | 默认关闭或由业务方控制 |
| R16 | `-parameters` 未开启影响路径参数名 | 中 | 保留既有编译前置条件与诊断 |

---

## 8. 分期与验收

### P0 阻断项实测

1. 用 JDK 21 `DocTrees` 在 `compile-testing`（现有 `APTTest` / `MenuController.txt`）中读取中文 Javadoc 与 `@param` / `@return`。
2. 构造含泛型、继承、枚举、record、Lombok DTO、循环引用的样例，验证类型可达闭包与 `visited` 去重，测量生成类体积。
3. 验证生成的 `@LabzenApiDoc` 能从 `HandlerMethod.getBeanType()` 读出，且 `OperationCustomizer` 能拿到并注入完整 schema 与描述。
4. 按基准版本（Spring Boot 3.5.15 / SpringDoc 2.x）核对定制器 API 与 `GlobalOpenApiCustomizer` 可用性。
5. 冒烟比对 `/v3/api-docs` 的 `paths` 与 `RequestMappingHandlerMapping` 实际注册结果（含 `/api` 前缀与版本 carrier）。
6. 验证「有 / 无 SpringDoc」两种 classpath 下条件装配的行为，并确认 `labzen.yml` 中 `mismatch-policy` 与 `merge-policy` 各取值的切换效果。

### 分期

| 阶段 | 交付 | 粗估 |
|---|---|---|
| P0 | 上述 6 项实测 | 4~6 人日 |
| P1 | `web-api` 契约、`web-processor` 类型闭包与完整 schema 元数据生成、`web-doc` 模块骨架与元数据读取 | 12~18 人日 |
| P2 | SpringDoc 四个适配器、结构指纹与 `labzen.yml` 策略、内置标准端点字典 | 8~12 人日 |
| P3 | NextDoc4j / Knife4j 双 UI 冒烟、接入清单文档、生产暴露策略 | 3~5 人日 |

> 粗估需按 P0 结果校准。

### 验收标准

1. 业务方源码零文档注解、零 `annotationProcessorPaths`、零 therapi 依赖，中文 Javadoc 出现在 `/v3/api-docs` 的字段与操作 `description`。
2. `components.schemas` 由元数据完整 schema 与 SpringDoc 反射结果按默认 `MERGE_FILL` 合成，`200` 响应为 `Response` 信封，`data` 引用对应 DTO schema；分页与文件下载正确表达。
3. `/v3/api-docs` 的 `paths` 与运行时 `RequestMappingHandlerMapping` 注册结果一致。
4. `labzen.yml` 中分别切换 `mismatch-policy` 与 `merge-policy` 的各取值，行为符合 §5 定义；默认 `WARN` + `MERGE_FILL` 下文档结构完整、中文描述齐全，差异仅记为诊断。
5. 修改单个 Controller 后增量编译，全部接口文档完整，无重复 `operationId`、无 `FilerException`。
6. 删除全部 Javadoc 仍能生成合法文档；文档阶段异常不影响 Controller 实现类生成，编译不失败。
7. 未引入 SpringDoc 的业务工程编译与运行行为无变化，无 `ClassNotFoundException`，且给出明确接入诊断。
8. （已划出 web-doc 交付范围）NextDoc4j 与 Knife4j 均能展示 tag、summary、字段描述、响应 schema，在线调试可发起请求。该项取决于消费方 UI 选型；web-doc 的交付契约为 `/v3/api-docs`，由第 1 / 2 / 3 / 9 项的集成断言覆盖。
9. `openapi` 字段值由所接入 SpringDoc 的配置决定，框架侧无硬编码版本号。

---

## 9. 剩余待确认

1. `web.doc.*` 配置接口定义在 `web-doc` 内（`@Configured(namespace = "web")`），是否与 `WebCoreConfiguration` 的命名空间协调？
2. SpringDoc 版本是否纳入 `web-parent` 的 `dependencyManagement` 统一管理？
3. 静态 JSON 路线（方案 A）是否保留为「离线归档 / 3.2 产物」场景的备选？

---

## 附录 A：框架内证据索引

| 主题 | 路径 |
|---|---|
| 父 POM 与版本基准 | `web-parent/pom.xml:6-11`、`:71-97` |
| 各模块 Spring 依赖为 provided | `web-api/pom.xml:28-38`、`web-core/pom.xml:79-84` |
| 运行时配置接口（`@Configured` 风格、前缀、版本 carrier、响应格式化） | `web-core/src/main/java/cn/labzen/web/meta/WebCoreConfiguration.java:11-67` |
| 全局 `/api` 前缀 | `web-core/src/main/java/cn/labzen/web/spring/LabzenWebConfigurer.java:62-69` |
| 版本前缀与自定义 HandlerMapping | `web-core/src/main/java/cn/labzen/web/spring/runtime/LabzenVersionedApiRequestMappingHandlerMapping.java:67-110` |
| 统一响应包装 / 信封 | `web-core/src/main/java/cn/labzen/web/spring/runtime/LabzenRestResponseBodyAdvice.java`、`web-api/src/main/java/cn/labzen/web/api/response/out/Response.java:3-15` |
| APT 泛型与类型解析范例 | `web-processor/src/main/java/cn/labzen/web/apt/processor/EvaluateFieldsProcessor.java:30-60`、`evaluate/generics/PrimaryServiceGenericsAssign.java:56-65`、`processor/EvaluateMethodsProcessor.java:122-131` |
| FQN 字符串常量模式 | `web-processor/src/main/java/cn/labzen/web/apt/definition/TypeNames.java` |
| 现有编译期 JSON 产物与运行时消费范式 | `web-processor/src/main/java/cn/labzen/web/apt/processor/MetadataGenerateProcessor.java`、`web-core/src/main/java/cn/labzen/web/log/LoggableControllerMetaRegistry.java` |
| 生成代码注解与参数注解能力 | `web-processor/src/main/java/cn/labzen/web/apt/internal/ClassCreator.java` |
| 自动装配注册点 | `web-core/src/main/resources/META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` |
| HTTP 状态码口径 | `.archives/http-status-response-policy.md` |
| 并列方案评估 | `.archives/openapi-apt-generation-assessment.md` |

## 附录 B：外部资料来源

| 来源 | URL |
|---|---|
| SpringDoc 官方文档（§3.14 Javadoc support、§6 属性、§13 FAQ 13.28 / 13.24） | https://springdoc.org/ |
| SpringDoc 定制与扩展示意 | https://deepwiki.com/springdoc/springdoc-openapi/8-customization-and-extension |
| Swagger Core 注解 artifact 说明（`io.swagger.core.v3:swagger-annotations`） | https://tessl.io/registry/tessl/maven-io-swagger-core-v3--swagger-annotations/2.2.0/files |
| NextDoc4j 官网 / 快速开始（依赖清单、Boot 3.5.x + SpringDoc 2.9.1） | https://nextdoc4j.top/ 、 https://nextdoc4j.top/guide/start/started.html |
| NextDoc4j 认证展示插件（插件机制、`NextDoc4jPathExcluder` SPI） | https://nextdoc4j.top/guide/plugin/authentication.html |
| Swagger Core `@Operation` / `@Parameter` / `@Schema` Javadoc | https://docs.swagger.io/swagger-core/v2.2.34/apidocs/ |
| 本地依赖基准（非在线） | `~/.m2/repository/cn/labzen/parent/21.3/parent-21.3.pom`、`~/.m2/repository/cn/labzen/labzen-bom/2.3/labzen-bom-2.3.pom` |
