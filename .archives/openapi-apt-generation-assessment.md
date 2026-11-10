# 基于 APT 的 OpenAPI 文档自动生成 — 方案评估

> 文档性质：方案评估（结论与决策清单，不含实现代码变更）
> 评估日期：2026-11-10
> 评估对象：在 `cn.labzen:web` 中，由 `web-processor` 在编译期解析 Controller 接口源码的 Javadoc、参数与签名信息，生成 OpenAPI 3.2 JSON；业务开发者用 Knife4j 指向该 JSON 进行 UI 渲染。

---

## 0. 结论摘要

**总体判断：有条件可行（Conditional Go）。** 技术链路成立，且 APT 是本项目中唯一能完整取得契约信息的阶段；但原始设想中有三处前提需要确认或修正。

| # | 前提修正 | 依据 |
|---|---------|------|
| 1 | 「OpenAPI 3.2 + Knife4j」存在版本绑定：上游 Knife4j `com.github.xiaoymin` 4.5.0（2024-01-08，最终版本）不具备 3.2 消费能力；支持合法 3.2 JSON 消费的是 `knife4j-next`（`com.baizhukui`）5.7.0+ 的 React UI。消费方 UI 选型必须一并确定 | §3 |
| 2 | 「APT 直接输出一份聚合 `openapi.json`」与增量编译、`Filer` 单路径单次写入约束冲突。推荐每 Controller 一份分片 JSON，聚合交给构建期合并或框架文档端点 | §4 D3 |
| 3 | 注释的结构化解析依赖 javac Tree API，且参数名保真依赖 `-parameters`。这两项应作为消费方的编译前置条件，与 `.archives/compiler-requirement-javac.md` 的既有约束合并管理 | §4 D1 / D6 |

**这条路线的独特价值（正向结论）：**

- 本项目的 Controller 契约是「接口 + SOURCE 保留注解」，实际运行的 `XxxControllerImpl` 由 APT 生成，类上不携带任何 Javadoc；`@LabzenController`、`@Abandoned`、`@Crypto` 等 9 个注解为 `@Retention(SOURCE)`，运行时不可见。**springdoc 一类运行时反射扫描在本项目中拿不到注释，也拿不到这些语义标记**。编译期是唯一完整信息源。
- OpenAPI 3.2 相对 3.1 完全向后兼容，仅版本号升级即构成合法 3.2 文档；本框架常规 CRUD 接口不需要 3.2 的流式媒体、`QUERY` 方法等新构造，**生成 3.2 的额外成本很低**。
- springdoc 生成侧仍只产出 3.0 / 3.1，Knife4j Next 明确「不承诺生成 3.2」。编译期生成 3.2 JSON 反而是当前生态中少数能真正产出 3.2 文档的路径，与 Knife4j Next 的「3.2 静态 JSON 消费」能力正好互补。

**主要工作量不在 JSON 序列化，而在两处：** 文档语义与运行时行为的对齐（URL、参数绑定、响应信封），以及 DTO `components.schemas` 的完整性。建议先做两项 POC 打通阻断项，再分期落地。

---

## 1. 现状核实（代码证据）

| 能力 | 位置 | 结论 |
|------|------|------|
| APT 入口唯一 | `web-processor/src/main/java/cn/labzen/web/apt/LabzenWebProcessor.java:33-37` | Java 21、`@SupportedAnnotationTypes` 仅 `cn.labzen.web.api.annotation.LabzenController`、`@AutoService(Processor.class)`；`process()` 返回 `true` |
| 阶段流水线 | `apt/processor/InternalProcessor.java:5-19` | sealed 接口 + 7 个优先级阶段，通过 `ServiceLoader` 按 `priority()` 排序加载 |
| 已有编译期 JSON 产物 | `apt/processor/MetadataGenerateProcessor.java:164-172` | `filer.createResource(CLASS_OUTPUT, "", "META-INF/labzen/{Name}.meta.json", source)`，手写 `toJson()` 序列化 |
| 已有「编译期产物 → 运行时消费」范式 | `web-core/.../log/LoggableControllerMetaRegistry.java:25-54` | 用 Jackson 扫描 `META-INF/labzen/*.meta.json` 并注册 |
| 方法/参数的编译期模型 | `apt/internal/element/ElementClass.java`、`ElementMethod.java:14-27`、`ElementParameter.java:12-30` | 仅保存 `TypeName`、名称、注解集合、方法体信息；**不保留原始 `javax.lang.model.element.Element` 引用，也没有 Javadoc 字段** |
| 注释解析 | 全仓检索 `getDocComment` / `DocTrees` / `com.sun.source` / javaparser / qdox | **0 命中**；`ReadSourceProcessor` 只取类名/包名/`TypeMirror`，不读源文件文本 |
| 参数名 | `apt/processor/EvaluateMethodsProcessor.java:133-149` | 从 `VariableElement.getSimpleName()` 取；存在 `arg0/arg1` 告警，要求消费方开启 `<parameters>true</parameters>` |
| 泛型展开 | `EvaluateMethodsProcessor.java:122-131` | 已有 `Types.asMemberOf(...)` → `ExecutableType` 解析 `StandardController<BS, RB, ID>` 实参 |
| 请求映射识别 | `apt/internal/Utils.java:17-30` | 硬编码 6 个 Spring 映射注解 FQN；`RequestMappingEvaluator` 负责建议生成 |
| 编译期配置 | `apt/config/ConfigLoader.java:25-71`、`ConfigKeys.java` | `labzen.web.config`（Properties），模块级 + Maven 根级合并；含 `processor.api-version.*`、`processor.resource-binding` 等 |
| Controller 注解 | `web-api/.../annotation/`（11 个 `public @interface`） | 9 个 `@Retention(SOURCE)`、`ResourceBody` 为 CLASS、`APIVersion` 为 RUNTIME；请求映射使用 Spring MVC 原生注解，无自定义映射注解 |
| 运行时语义 | `web-core/.../spring/LabzenWebConfigurer.java:57-70`、`LabzenVersionedApiRequestMappingHandlerMapping.java:47-72`、`response/out/Response.java:13` | 全局前缀默认 `/api`；版本 carrier 影响 URI / `produces` / 请求参数；响应统一为 `Response(code, message, meta, data)` |
| HTTP 状态口径 | `.archives/http-status-response-policy.md:3-15` | HTTP 恒 200，真实状态承载于信封 `code` |
| 文档生态依赖 | 5 个 pom + 全仓检索 `swagger\|springdoc\|knife4j\|@Operation\|@Schema` | **0 命中**，无既有实现或冲突需兼容 |
| 规划状态 | `TODO.md:7` | `- [ ] 自动生成API文档` 为未完成项 |

---

## 2. 需求拆解：OpenAPI 字段的信息源与可得性

| OpenAPI 字段 | 编译期信息源 | 可得性 |
|---|---|---|
| `info` / `servers` | 业务方文档配置、约定 | 可；运行时前缀在 `labzen.yml`，APT 不可见（见 D5） |
| `paths` / HTTP 方法 | 类级与方法级 `@*Mapping` | 可；完整路径还需拼接全局前缀与版本前缀 |
| `tags` / `operationId` / `summary` | 接口类 Javadoc、方法 Javadoc 首句、类名+方法名 | 可（源码 Controller） |
| `description` | 方法 Javadoc 正文 | 可；需清洗 HTML、`{@link}`、`{@code}`、`@inheritDoc` |
| `parameters[].description` | 方法 Javadoc 的 `@param` 块标签 | 需结构化解析（见 D1） |
| `parameters[].name` | `VariableElement.getSimpleName()` | 部分可（见 D6） |
| `parameters[].in` / `requestBody` | `@ResourceBody`（受 `processor.resource-binding` 影响）、`@RequestParam` / `@PathVariable` / `@ModelAttribute` / `@RequestBody` / `MultipartFile` | 可，但必须复用同一份 `Config` 才能与运行时一致（见 D6） |
| `responses` | `Result` / `Response` 信封、`Pagination`、`FileResult` | 可；需固定信封 schema（见 D7） |
| `components.schemas` | DTO 的 `TypeMirror`、字段 Javadoc、校验注解 | 部分可（见 D8） |
| `deprecated` | `@Abandoned` / `@Deprecated` | 可 |
| `security` | 框架无权限/鉴权注解，由业务方声明 | 不可得，需配置项或显式声明机制 |
| `x-*` 扩展 | SOURCE 注解（`@Caching` / `@Crypto` / `@Monitor` / `@Threshold` / `@MappingVersion`） | 可；这些注解运行时不可见，正是编译期生成的优势场景 |

**范围界定：** 当前 `@SupportedAnnotationTypes` 仅声明 `@LabzenController`，覆盖的是 `LabzenController` / `SimplestController` / `StandardController` / `FileController` 继承体系的**接口**。普通 `@RestController` 类不在覆盖范围（见 D4，列为待确认决策点）。

---

## 3. 外部生态事实核实

来源访问日期均为 2026-11-10，完整 URL 见附录 B。

| 事实 | 说明 |
|---|---|
| OpenAPI 3.2.0 于 **2025-09-19** 发布 | 第三方盘点（API Evangelist, 2026-10-09）记载发布日期；同期文章指出「一年后多数 API 工具仍不能完整读取 3.2」 |
| 3.2 **完全向后兼容 3.1** | OpenAPI 官方学习站《Upgrading from OpenAPI 3.1 to 3.2》明确：无破坏性变更，一份 3.1 文档的版本号字段取 `3.2.0` 即构成合法 3.2 文档，新特性按需渐进采用 |
| 3.2 新增能力 | 层级 tags（`parent` / `kind` / `summary`）、`QUERY` 固定字段与 `additionalOperations`、`$self` 文档自引用、`itemSchema` 顺序/流式媒体、`dataValue` / `serializedValue`、`server.name`、`discriminator.defaultMapping`、OAuth2 Device Authorization 等 |
| 本框架可用到的 3.2 特性很少 | 常规 CRUD 接口用不到 QUERY / 流式媒体；可用的是 tags 层级、`$self`、`info.summary` 一类展示增强 |
| Swagger 官方生态已支持 3.2 | Swagger 官方博客宣布 Swagger UI / Client / Editor / ApiDOM 全面支持 3.2.0 |
| **springdoc 生成侧仍为 3.0 / 3.1** | Knife4j Next 发布说明反复声明「生产 springdoc 仍生成 3.0 / 3.1，不承诺生成 3.2」，并明确仅修改版本字符串不等于具备 3.2 生成能力 |
| 上游 Knife4j 4.5.0 已停止维护 | `com.github.xiaoymin:knife4j-openapi3-jakarta-spring-boot-starter` 4.5.0 发布于 2024-01-08，为上游最终版本；基于 springdoc + Vue UI，官方能力说明为兼容 OAS 2.0 / 3.0 |
| 支持 3.2 消费的是 Knife4j Next | `com.baizhukui` 5.x 产品线：**5.7.0** 起 React UI 发布「OpenAPI 3.2.x 文档消费」，独立解析、不降级成 3.1；撰写时最新为 **5.8.1** |
| Knife4j Next 静态 JSON 接入方式 | ① 前端独立部署 + `group.json`（`url` / `location` 指向静态 JSON，支持多分组）；② 嵌入模式 `window.__KNIFE4X_CONFIG__`（`specUrl` / `basePath`），直接加载单一 OpenAPI 3 文档且不请求 Java discovery 端点；③ 聚合 Desktop 的 Disk 模式直接放置 JSON 文件 |
| 静态 JSON 模式的限制 | 官方部署文档明确：**只能浏览文档，无法在线调试**（请求到不了后端）；如需调试须反向代理后端 |
| springdoc 的静态文档属性 | `springdoc.swagger-ui.url` 指向静态规范文件，`springdoc.swagger-ui.configUrl` 指向外部 `swagger-config`；可配合 `springdoc.api-docs.enabled=false` 关闭运行时生成 |

**由此得出的两条硬结论：**

1. 用户设想的链路（APT 产出 3.2 JSON → Knife4j 指向该 JSON 渲染）**在 Knife4j Next 5.7.0+ 上是被官方支持的**，且 5.7.0 发布说明明确提到「WebJar `doc.html`、聚合 disk 与 Knife4x SpecURL 可承载合法 3.2 JSON」。
2. 若消费方绑定的是上游 4.5.0 starter，则 3.2 JSON 存在渲染失败或降级风险。**生成器应提供 `processor.openapi.version` 一类目标版本配置**，在同一套语义模型上可输出 `3.0.3` / `3.1.0` / `3.2.0`；默认值按需求设为 `3.2.0`，消费方 UI 不支持时显式降级。注意 3.0 与 3.1 的 JSON Schema 方言不同（`nullable: true` 对应 `type: ["string","null"]`），需要分支序列化。

---

## 4. 关键技术难点与建议

### D1 注释读取的 API 选择与边界（阻断项，需 POC）

- `Elements.getDocComment(Element)` 是 JSR 269 标准方法，对**参与本轮编译的源码元素**返回 Javadoc 原文；对 classpath 中已编译的二进制元素返回 `null`。
- 方法参数 `VariableElement` 上没有独立的 docComment，`@param` 描述属于**方法注释的块标签**。因此「解析参数注释」等价于解析方法 Javadoc 的块标签，不能对每个参数单独调用 `getDocComment` 了事。
- 建议优先使用 JDK 21 自带的 `com.sun.source.util.DocTrees` + `com.sun.source.doctree.DocCommentTree` 做结构化解析：可稳定取得首句、正文、`@param` / `@return` / `@deprecated` 块标签及其名称与描述，属于 `jdk.compiler` 公开 API，无需引入 javaparser / qdox 等第三方依赖。`Elements.getDocComment` + 正则块标签切分作为降级路径。
- `DocTrees` / `Trees` 属 javac Tree API，ECJ 支持不完整，与 `.archives/compiler-requirement-javac.md` 已确立的「必须使用 javac」约束方向一致，应把 javac 写成文档生成能力的显式前置条件。
- **POC 验收点**：在现有 `compile-testing` 测试（`APTTest`）中，对带中文 Javadoc 与 `@param` 的 `MenuController.txt` 验证 `getDocComment` 与 `DocTrees` 在 JDK 21 + javac 下的实际行为，包括 Javadoc 中 HTML 标签、`{@link}`、`@inheritDoc` 的表现。

### D2 内置父接口的注释不可见

- `EvaluateMethodsProcessor.collectMethods()` 递归收集父接口方法，`StandardController` / `SimplestController` / `FileController` 位于 `web-api` jar 中，属二进制元素，其 Javadoc 在编译期不可读。
- 这直接影响标准 6 个端点（`create/edit/remove/removes/info/find`）与文件端点的 `summary` / `description` / 参数描述——它们恰是业务方最需要文档化的部分。
- 建议三选一：① 框架内置一份「标准端点描述字典」资源随 jar 发布；② `web` 库构建时把内置接口的 Javadoc 抽取为资源文件；③ 由业务方在文档配置中覆写。同时需定义 `@inheritDoc` 与子接口覆写方法的注释合并优先级。

### D3 聚合文件、增量编译与 `Filer` 约束（阻断项）

- `Filer.createResource` 对同一路径在一次编译中重复创建会抛 `FilerException`；聚合文件只能在 `processingOver()` 一次性写出，而 `LabzenWebProcessor.process():94-105` 在该分支只做清理与失败报告，没有汇总钩子。
- 增量编译（Maven 仅重编译变更类、IDEA / ECJ 复用处理器实例）下，聚合文件只会包含本轮参与的 Controller，**静默丢失其它接口**，且现有代码已明确为兼容 ECJ 复用而清空累积状态。
- 建议 APT 只产出**每 Controller 一份分片文档**（与现有 `{Name}.meta.json` 一一对应，天然幂等、不受增量编译影响），聚合交由下列方式之一：
  - (a) 构建期合并：Maven 插件或 CLI 扫描分片，合并为单一 `openapi.json`；
  - (b) 运行时合并：`web-core` 扫描 `classpath*:/META-INF/labzen/openapi/*.json`，合并后通过文档端点暴露（`LoggableControllerMetaRegistry` 已示范该模式）；
  - (c) 不合并：直接利用 Knife4j `group.json` 的多分组能力，一个模块/一组 Controller 对应一个分组。
- 方式 (c) 把「APT 无法跨模块聚合」这一约束直接转化为 Knife4j 原生能力，是成本最低的路径。

### D4 `@SupportedAnnotationTypes` 的范围

- 当前处理器声明单一注解且 `process()` 返回 `true`（独占声明）。若采用 `"*"` 声明以覆盖普通 `@RestController`，会吞掉所有注解轮次，干扰同轮的 Lombok / MapStruct 等处理器。
- 建议 P0 明确限定在 `@LabzenController` 体系内；覆盖普通 Spring Controller 属于独立课题，应由单独注册的 Processor（独立 SPI 条目、`process()` 返回 `false`）承担，避免影响现有代码生成主链路。

### D5 文档路径与运行时语义对齐

- 运行时的完整路径 = 全局前缀（`LabzenWebConfigurer` 默认 `/api`）+ 版本前缀（carrier=URI）+ 类级 `@RequestMapping` + 方法级映射；`produces` / `params` 在 carrier=HEADER / PARAMETER 时被改写；`@APIVersion` 由 `LabzenVersionedApiRequestMappingHandlerMapping` 参与拼接。
- 编译期只能读 `labzen.web.config` 中的 `processor.*`，运行时 `web.core.*` 配置位于 `labzen.yml`，APT 不可见。若把前缀硬编码进编译产物，文档路径会与实际路径漂移。
- 建议：生成器只输出**相对于服务根的路径**，把前缀、`servers[].url`、版本策略作为业务方文档配置项显式提供；并在验收中用 `RequestMappingHandlerMapping` 的实际注册结果与 JSON 中的 `paths` 做一致性比对。

### D6 参数 `in` / `requestBody` 判定与参数名保真

- `@ResourceBody` 在编译期按 `processor.resource-binding=FORM|JSON` 落为 `@ModelAttribute` 或 `@RequestBody`，显式 Spring 绑定注解优先；`Pageable` 由 `PageableCompatibleArgumentResolver` 接管并支持 `paging=1,20,field!+` 紧凑参数；`MultipartFile` 属文件上传。OpenAPI 需分别建模 query / path / form / JSON body / multipart，判定必须复用同一份 `Config` 实例。
- 参数名风险：`web-api` 内置接口以二进制形式参与 `collectMethods`，若其编译产物未携带 `MethodParameters` 属性，APT 读到的参数名会是 `arg0` 一类合成名（现有 `EvaluateMethodsProcessor.java:138-149` 的告警正对应此情形）。这会让 `@PathVariable ID id` 在文档中变成 `arg0`，路径占位符与参数对不上。
- 建议：把 `-parameters` 列为消费方与 `web-api` 发布构建的硬性前置条件；对内置接口提供预置参数名映射作为兜底；文档生成器在检测到 `argN` 时给出明确诊断而非静默产出。

### D7 响应建模

- 统一信封 `Response(int code, String message, Meta meta, Object data)`，HTTP 恒 200，真实状态在 `code`；分页时 `meta.pagination` 承载分页信息、`data` 为 `records()`；`FileResult` 是二进制下载例外。
- 建议在 `components.schemas` 中固定 `ResponseEnvelope` / `Meta` / `Pagination` 等 schema，具体 `data` 用 `allOf` 或引用具体 DTO schema 组合；`FileResult` 输出 `application/octet-stream` + `format: binary`。
- 绑定失败 / 校验失败 / 业务异常同样以 HTTP 200 + 信封 `code` 表达，**不可写成 HTTP 4xx 响应**，否则与 `.archives/http-status-response-policy.md` 的口径冲突。错误码集合可放入 `code` 的枚举或 `x-*` 扩展说明。

### D8 `components.schemas` 的完整性

- 需从 `TypeMirror` 递归展开 DTO：Lombok 生成的成员在 APT Element 模型中不可见；`record` 组件需按 `RecordComponentElement` 读取；Jackson 的 `@JsonProperty` / `@JsonIgnore` / 命名策略、泛型容器、枚举、继承、循环引用均需规则。
- 建议 P0 只产出「字段名 + 基础类型 + 字段 Javadoc 描述」的基础 schema，复杂场景以 `type: object` 占位并附 `x-*` 说明；完整 Schema 生成列为 P1，并对外明确其能力边界不等价于 springdoc 的运行时模型解析。

### D9 3.2 特性的取舍

- 核心结构按 3.1 语义生成、声明 `openapi: 3.2.0`、仅少量使用 3.2 原生字段（如 `tags[].summary` / `parent` / `kind` 表达 Controller 分组层级）。这样同一套语义模型可通过 `processor.openapi.version` 输出三个版本，成本可控。
- 3.2 的 `description` 采用 CommonMark；Javadoc 中的 `<p>` / `<ul>` / `{@link}` / `{@code}` 需要定义清洗与转换规则（例如 `{@link}` 转内联代码、`<p>` 转空行），避免 UI 中出现原始标签。

### D10 静态文件的可访问性与安全

- APT 输出到 `CLASS_OUTPUT` 即 jar 内 `META-INF/...`，Spring Boot 默认静态资源目录（`classpath:/static/` 等）不含该路径，浏览器无法直接按 URL 取到。
- 三种可行接入见 §5；无论哪种，生产环境应默认关闭文档暴露（Knife4j 官方给出 Nginx 403 / Basic 认证 / 内网限制三种做法）。

### D11 生成失败不得阻断编译

- `processEachController()` 用 try/catch + 延迟重试包裹整条流水线；文档生成器若抛异常，会连带影响 Controller 实现类的生成与重试计数。
- 建议文档阶段内部消化异常，仅以 `Messager` 报 WARNING。
- 现有 `MetadataGenerateProcessor.toJson():70-114` 的手写序列化只处理 `\` `"` `\n` `\r` `\t`，未覆盖 `\b` `\f`、其余控制字符与 U+2028/U+2029；Javadoc 正文含中文与 HTML 时风险上升。建议引入轻量 JSON 库（APT 侧当前无 Jackson/Gson），或采用完整的标准转义实现。
- 另注：现有 `.meta.json` 的方法 key 为签名 MD5 前 5 位 hex，且 `ElementMethod.equals()` 基于类型简名 + 方法名构造的 `keyword()`，存在同名类型简名冲突与哈希碰撞可能。`operationId` 应使用「接口全限定名 + 完整签名」的稳定构造，不复用该 hash。

---

## 5. Knife4j 接入路径评估

| 路径 | 做法 | 3.2 支持 | 在线调试 | 评价 |
|---|---|---|---|---|
| **A. Knife4j Next 前端独立部署 + `group.json`** | 提取 `knife4j-openapi3-ui` webjar 静态资源，`group.json` 中每个 `url` / `location` 指向一份分片或合并后的 JSON | 5.7.0+ 支持 | 否 | **推荐**。官方明确支持静态 JSON 与 3.2 消费，多分组天然承接分片产物；适合文档归档、离线预览 |
| **B. Knife4j Next 嵌入模式** | `window.__KNIFE4X_CONFIG__` 配置 `specUrl` / `basePath`，直接加载单一 OpenAPI 3 文档，不请求 Java discovery 端点 | 5.7.0+ 支持 | 否 | 单文档场景最轻量，与「业务方指向 JSON」的描述最贴合 |
| **C. springdoc Swagger UI 兼容路径** | `springdoc.api-docs.enabled=false` + `springdoc.swagger-ui.url=/openapi.json`（或 `configUrl` 指向自定义 swagger-config） | 需降级到 3.0.3 / 3.1.0 | 是 | 适合消费方仍使用上游 4.5.0 starter；**Knife4j `doc.html` 是否遵循 `springdoc.swagger-ui.url` 缺少官方证据，必须 POC 验证** |
| **D. 框架提供文档端点** | `web-core` 扫描并合并分片 JSON，暴露 `/v3/api-docs`（或自定义路径），Knife4j 指向该端点 | 取决于 UI | 是 | 同时解决聚合与静态资源暴露；代价是引入运行时组件、classpath 扫描开销与生产安全面 |

**推荐组合：** A（或 B）+ 每 Controller 分片 JSON + 构建期合并为按模块分组的文档；D 作为后续的体验增强。若业务方明确要求「文档页内在线调试」，则 A/B 的静态模式不满足，需走 D 或 C，这一点应作为决策点向业务方确认。

---

## 6. 实现路径候选与取舍

| 方案 | 描述 | 优点 | 缺点 |
|---|---|---|---|
| **方案 1（推荐）** | 在现有 SPI 流水线新增一个 `InternalProcessor` 阶段（优先级 8），复用 `ControllerContext.getRoot()`、`Config`、`Filer` 与 `Element*` 模型，每 Controller 输出一份分片 OpenAPI JSON | 改动面最小；与 `.meta.json` 共用解析结果；故障域与现有链路一致 | 需在 `ElementClass` / `ElementMethod` / `ElementParameter` 上补充文档字段或原始 `Element` 引用；覆盖范围受 `@SupportedAnnotationTypes` 限制 |
| **方案 2** | 注册独立的 `AbstractProcessor`，单独扫描与建模 | 故障隔离；可精确声明所需注解类型而不干扰主处理器 | 重复解析注解与泛型；两套模型与配置加载；仍需解决跨轮聚合 |
| **方案 3（不推荐）** | 编译期为生成的 Impl 类补 Swagger 注解，运行时由 springdoc 产出文档 | 复用成熟生态 | 注解需运行时可见，与 SOURCE 保留注解体系相冲突；Impl 类由模板生成、改动面大；**仍然拿不到 Javadoc**，等于放弃本需求的核心价值；springdoc 也不产出 3.2 |

方案 2 适用于需要覆盖普通 Spring Controller 的场景；P0 阶段采用方案 1 即可满足 `LabzenController` 体系内的全部接口。

**关于模型扩展的落点：** 现有内存模型丢弃了原始 `Element`。推荐在 `EvaluateMethodsProcessor.parseMethod()`（`:120-191`）与 `readParameters()`（`:200-216`）阶段把 Javadoc 解析结果写入 `ElementMethod` / `ElementParameter` / `ElementClass` 的新增字段，而不是在文档阶段按签名反查 `ExecutableElement`——现有 `keyword()` 与 5 位 hash 不足以在重载、泛型展开后唯一定位原始方法。

---

## 7. 风险清单

| 编号 | 风险 | 等级 | 影响 | 缓解 |
|---|---|---|---|---|
| R1 | 消费方 UI 为上游 Knife4j 4.5.0，不支持 3.2 | 高 | 文档渲染失败或被降级 | 决策点确认 UI；提供 `processor.openapi.version` 可配置；POC 实测 |
| R2 | 增量编译导致聚合文档缺接口 | 高 | 文档静默失真 | 分片产物 + 外部合并 / `group.json` 多分组 |
| R3 | 编译期配置与运行时配置漂移 | 高 | path、参数、版本描述与实际不符 | 只输出相对 path；前缀与 server 由业务方配置；一致性验收 |
| R4 | `-parameters` 缺失导致参数名为 `argN` | 中高 | 路径参数与文档对不上 | 列为编译前置条件；内置接口预置映射；编译期诊断 |
| R5 | 依赖 jar 中内置接口 Javadoc 不可读 | 中 | 标准 6 端点无描述 | 内置描述字典 / 构建期抽取 / 业务方覆写 |
| R6 | DTO Schema 不完整（Lombok、Jackson、泛型、循环引用） | 中 | UI 中模型字段缺失 | 分期实现；复杂类型占位 + `x-*` 说明并公开能力边界 |
| R7 | `DocTrees` 依赖 javac Tree API | 中 | ECJ / 部分 IDEA 编译配置下取不到注释 | 与既有「必须 javac」约束合并；提供 `getDocComment` 降级路径 |
| R8 | 手写 JSON 转义不完整 | 中 | 产出非法 JSON，UI 直接报错 | 引入轻量 JSON 库或完整转义实现；加入官方 3.2 schema 校验门禁 |
| R9 | 文档端点 / 静态资源在生产暴露 | 中 | 接口信息泄露 | 默认关闭；提供 Nginx / Basic / 内网限制配置指引 |
| R10 | 静态 JSON 模式无法在线调试，与业务方预期不符 | 中 | 交付体验落差 | 决策点提前确认；需要调试时走路径 D |
| R11 | 3.2 工具链整体滞后（校验器、代码生成器、网关） | 中低 | 文档只能用于 UI 展示，难以进入治理链路 | 保留 3.0.3 / 3.1.0 输出能力 |
| R12 | 文档阶段异常连带影响 Controller 实现类生成 | 中低 | 编译失败或重试 | 阶段内捕获异常，仅 WARNING |

---

## 8. 分期建议与工作量粗估

| 阶段 | 交付 | 前置 | 粗估 |
|---|---|---|---|
| **P0 阻断项 POC** | ① `DocTrees` / `getDocComment` 在 JDK 21 + javac 下读取中文 Javadoc 与 `@param` 的验证；② Knife4j Next 5.7.0+ 静态 JSON 渲染 3.2 文档的验证（含 `group.json` 与嵌入模式） | 无 | 2~3 人日 |
| **P1 最小可用** | 每 Controller 一份分片 JSON：`info` / `tags` / `paths` / HTTP 方法 / `summary` / `description` / 参数名与 `in` / `deprecated`；配置项加载；JSON 完整转义；编译期诊断 | P0 ① | 5~8 人日 |
| **P2 语义完整** | `components.schemas` 基础 DTO 展开、统一 `Response` 信封与分页 / 文件下载 schema、`@ResourceBody` FORM/JSON 双模式、校验注解映射、Javadoc 清洗规则 | P1 | 8~12 人日 |
| **P3 版本与聚合** | `processor.openapi.version` 多版本输出、3.2 层级 tags / `$self`、构建期合并工具或框架文档端点、`group.json` 契约与安全配置指引 | P1 + P0 ② | 5~8 人日 |

> 以上为方案评估阶段的粗估，需在 P0 完成后按实测结果校准。

---

## 9. 待确认决策点（建议逐项拍板后再进入实现）

1. **目标版本**：固定 `3.2.0`，还是提供 `3.0.3` / `3.1.0` / `3.2.0` 可配置（默认 `3.2.0`）？
2. **消费方 UI**：采用 Knife4j Next 5.7.0+，还是继续上游 4.5.0？是否接受「静态 JSON 模式只能浏览、不能在线调试」？
3. **覆盖范围**：仅 `LabzenController` 接口体系，还是包含普通 `@RestController`？
4. **产物形态**：每 Controller 分片 + 构建期合并 + `group.json`；还是由 `web-core` 提供运行时文档端点？
5. **内置端点描述**：`StandardController` 等 6 个标准端点的描述取自内置字典、构建期 Javadoc 抽取，还是业务方覆写？
6. **Javadoc 规范**：是否要求 `@param` 齐备？是否允许 Markdown / HTML？是否引入自定义块标签（如 `@apiTag`、`@apiExample`）承载 `tags` 与示例？
7. **配置文件**：扩展现有 `labzen.web.config`（Properties），还是新增独立的 `openapi.yml`？
8. **SOURCE 注解是否入文档**：`@Caching` / `@Crypto` / `@Monitor` / `@Threshold` / `@MappingVersion` 等是否映射为 `x-*` 扩展？
9. **`servers` 与前缀**：全局前缀、版本策略、服务地址由业务方文档配置提供，还是由框架在运行时注入？
10. **生产暴露策略**：文档资源默认关闭，还是由业务方自行控制？
11. **`securitySchemes`**：框架无鉴权注解，是否需要业务方通过配置声明？

---

## 10. 建议的验收标准

1. `mvn clean compile`（javac）后，每个 `@LabzenController` 接口产出一份 JSON 分片，文件位于约定的 `CLASS_OUTPUT` 路径。
2. 产物通过 OpenAPI 3.2 官方 JSON Schema 校验；中文 Javadoc 无乱码、无非法控制字符、无未转义引号。
3. 以 `MenuController` 为样例：JSON 中的 HTTP 方法、path、参数名与 `.meta.json` 及运行时 `RequestMappingHandlerMapping` 注册结果三者一致。
4. 修改单个 Controller 后执行增量编译，全部接口文档仍完整，无 `FilerException`、无重复 `operationId`。
5. 删除全部 Javadoc 仍能生成合法文档；文档生成阶段出现异常时，Controller 实现类照常生成，编译不失败。
6. 未开启 `-parameters` 时给出明确编译诊断，产物中不出现 `argN` 参数名。
7. Knife4j Next 静态 JSON 模式可正确渲染 tag、`summary`、参数描述与响应 schema。
8. 配置为 `3.0.3` / `3.1.0` 时，产物分别通过对应版本的官方 schema 校验。

---

## 附录 A：关键代码证据索引

| 主题 | 路径 |
|---|---|
| APT 入口、round 与增量状态清理 | `web-processor/src/main/java/cn/labzen/web/apt/LabzenWebProcessor.java` |
| 阶段优先级与 SPI | `web-processor/src/main/java/cn/labzen/web/apt/processor/InternalProcessor.java`、`src/main/resources/META-INF/services/` |
| 现有 JSON 产物与手写序列化 | `web-processor/src/main/java/cn/labzen/web/apt/processor/MetadataGenerateProcessor.java` |
| 方法/参数解析、泛型展开、参数名告警 | `web-processor/src/main/java/cn/labzen/web/apt/processor/EvaluateMethodsProcessor.java` |
| 内存模型 | `web-processor/src/main/java/cn/labzen/web/apt/internal/element/`、`internal/context/ControllerContext.java` |
| 编译期配置 | `web-processor/src/main/java/cn/labzen/web/apt/config/Config.java`、`ConfigKeys.java`、`ConfigLoader.java` |
| 映射注解白名单 | `web-processor/src/main/java/cn/labzen/web/apt/internal/Utils.java` |
| 标准端点定义 | `web-api/src/main/java/cn/labzen/web/api/controller/StandardController.java`、`FileController.java` |
| 响应信封与结果类型 | `web-api/src/main/java/cn/labzen/web/api/response/out/Response.java`、`response/result/` |
| 运行时编译期产物消费范例 | `web-core/src/main/java/cn/labzen/web/log/LoggableControllerMetaRegistry.java` |
| 全局前缀与版本路由 | `web-core/src/main/java/cn/labzen/web/spring/LabzenWebConfigurer.java`、`LabzenVersionedApiRequestMappingHandlerMapping.java` |
| 编译前置约束 / HTTP 口径 | `.archives/compiler-requirement-javac.md`、`.archives/http-status-response-policy.md`、`.archives/resource-body-binding.md` |
| APT 测试入口 | `web-processor/src/test/java/cn/labzen/web/apt/APTTest.java`、`src/test/resources/MenuController.txt` |

## 附录 B：外部资料来源

| 来源 | URL |
|---|---|
| OpenAPI 官方学习站《Upgrading from OpenAPI 3.1 to 3.2》 | https://learn.openapis.org/upgrading/v3.1-to-v3.2 |
| Swagger 官方博客《Swagger launches support for OpenAPI 3.2.0》 | https://swagger.io/blog/swagger-launches-support-for-openapi-3-2-0/ |
| API Evangelist《A Year After OpenAPI 3.2, Most API Tooling Cannot Read It》（2026-10-09，含 2025-09-19 发布日期） | https://apievangelist.com/2026/10/09/a-year-after-openapi-3-2-most-api-tooling-cannot-read-it |
| Knife4j Next 发布说明（5.7.0 起 3.2 消费；5.8.1 当前版本；上游 4.5.0 为最终版本） | https://knife4jnext.com/release-notes |
| Knife4j Next《前端独立部署》（静态 JSON + `group.json`、限制） | https://knife4jnext.com/guide/deployment |
| Knife4j 官方文档《Disk 本地配置模式》 | https://doc.xiaominfo.com/docs/middleware-sources/desktop/config-disk |
| Knife4j 官方文档首页（能力范围 OAS 2.0 / 3.0） | https://doc.xiaominfo.com/ |
| springdoc Swagger UI 属性参考（`configUrl` 等） | https://springdoc.org/ui-properties.html |
