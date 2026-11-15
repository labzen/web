# Labzen Web API 文档自动化 · 业务方使用指南

> 面向业务应用开发者：如何接入文档模块、接口怎么写才可文档化、文档内容从哪来、生产环境如何暴露。

## 0. 这是什么

`web-doc` 在运行期把三类信息合并成 OpenAPI 文档，输出到 SpringDoc 的 `/v3/api-docs`：

| 信息源 | 提供什么 | 是否必需 |
|---|---|---|
| SpringDoc 反射 | 接口路径、HTTP 方法、参数、请求体与响应体结构 | 必需（框架自动） |
| 标准端点模板 | 9 类标准端点的摘要、说明、成功响应与参数描述 | 自动生效，无需配置 |
| APT 文档元数据 | 自定义方法摘要与说明、字段中文描述、枚举释义、校验约束文案 | 可选（需 `web-processor`） |

Controller 实现由框架在启动期生成（默认 JDK 动态代理），业务方只写接口。文档模块对 Controller 的实现方式无感知。

## 1. 接入步骤

### 1.1 依赖

**Maven**

```xml
<!-- 接口与注解 -->
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-api</artifactId>
</dependency>

<!-- 运行时装配 + 文档合并 -->
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-core</artifactId>
</dependency>
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-doc</artifactId>
</dependency>

<!-- 可选：Swagger UI 页面（web-doc 已传递 springdoc API，UI 需单独引入其一） -->
<dependency>
  <groupId>org.springdoc</groupId>
  <artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
</dependency>
```

可选：需要字段级中文描述时再加 APT 依赖，见第 4 章。

**Gradle**

```groovy
implementation 'cn.labzen:web-api'
implementation 'cn.labzen:web-core'
implementation 'cn.labzen:web-doc'
implementation 'org.springdoc:springdoc-openapi-starter-webmvc-ui'   // 可选
```

### 1.2 编写控制器接口

- 接口标注 `@LabzenRestController`；
- 继承 `StandardController<BS, RB, ID>` 或 `SimplestController<BS>`，需要文件导入导出时叠加 `FileController<RB>`；
- 自定义方法按需写 Javadoc（摘要来源）；
- 类级 `@RequestMapping` 指定资源路径，方法级用 `@GetMapping` / `@PostMapping` 等。

```java
/**
 * 订单
 */
@LabzenRestController
@RequestMapping("/order")
public interface OrderController extends StandardController<OrderService, OrderDto, Long> {

  /**
   * 提交订单
   */
  @PostMapping("/submit")
  Result submit(@Validated @ResourceBody OrderDto order);
}
```

### 1.3 启动并查看

- 应用启动后访问 `/v3/api-docs`（JSON）或 `/swagger-ui.html`（UI）；
- 启动日志出现 `web-doc 已装配：检测到 SpringDoc，mismatch-policy=..., merge-policy=...` 即装配成功；
- 未出现该日志时，检查 classpath 是否有 SpringDoc、`web.doc.enabled` 是否为 `true`。

## 2. 文档内容的来源与优先级

合并优先级（高 → 低）：

1. 业务代码中显式声明的 OpenAPI 注解（`@Operation` / `@Parameter` / `@Schema` 等）；
2. APT 文档元数据（Javadoc 与校验注解抽取）；
3. 标准端点模板（`@StandardEndpoint`）；
4. SpringDoc 反射得到的结构。

| 文档内容 | 来源 | 需要 APT |
|---|---|---|
| 接口路径、方法、参数类型、请求/响应结构 | 反射 | 否 |
| 标准端点（CRUD / 文件）的摘要、说明、成功响应、参数说明 | 标准端点模板 | 否 |
| 自定义方法的摘要与说明 | Javadoc（经 APT） | 是 |
| 请求/响应字段的中文描述 | 字段 Javadoc（经 APT） | 是 |
| 枚举可选值与释义 | 枚举常量 Javadoc（经 APT） | 是 |
| 校验约束（`@NotNull` / `@Size` / `@Min` / `@Max` / `@Pattern` 等） | 校验注解（经 APT） | 是 |
| `servers[].url` 的 API 前缀修正 | `web.doc.server.api-prefix` | 否 |
| `Meta` / `Pagination` / `Cache` / `Security` 组件登记 | 全局定制器 | 否 |
| `Result` 响应信封、`FileResult` 二进制呈现 | 元数据驱动的接口定制器 | 是（详见 5） |

## 3. 标准端点文案

继承模板接口即自动获得以下端点的默认文案，无需写任何注释：

| 端点类型 | 默认摘要 | 来源接口 |
|---|---|---|
| `CREATE` | 创建资源 | `StandardController#create` |
| `EDIT` | 修改资源 | `StandardController#edit` |
| `REMOVE` | 删除资源 | `StandardController#remove` |
| `REMOVES` | 批量删除资源 | `StandardController#removes` |
| `INFO` | 查询资源详情 | `StandardController#info` |
| `FIND` | 查询资源列表 | `StandardController#find` |
| `FILE_EXPORT` | 导出资源 | `FileController#exports` |
| `FILE_IMPORT` | 导入资源 | `FileController#imports` |
| `FILE_IMPORT_TEMPLATE` | 下载导入模板 | `FileController#importTemplate` |

覆盖规则：在业务接口中重声明该方法并显式写 `@Operation` / Javadoc，业务声明优先；模板只填充仍为空的字段。

被 `@Abandoned` 标记的端点不注册映射，因此不会出现在文档中。

## 4. 完整文档：引入 APT 元数据

需要字段中文描述、枚举释义与校验文案时，追加：

```xml
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-processor</artifactId>
  <version>1.4.0-SNAPSHOT</version>
  <scope>provided</scope>
</dependency>
```

Gradle 使用 `annotationProcessor 'cn.labzen:web-processor'`。

同时必须在配置中关闭启动期实现，由 APT 生成的实现类承接 Controller：

```yaml
web:
  core:
    controller:
      enable-startup-initialize: false
```

两项约束：

- `web-processor` 不进入中央仓库发布包，需通过内部仓库或本地构建获取；
- APT 产物与启动期实现互斥：`enable-startup-initialize=true` 且 classpath 存在 `META-INF/labzen/*.meta.json` 或 `*ControllerDoc.class` 时，应用启动终止并给出产物清单。

APT 侧的编译期配置由项目根的 `labzen.web.config` 提供，仅三项与本模块相关：

| 配置键 | 默认值 | 说明 |
|---|---|---|
| `processor.doc.enabled` | `true` | 是否生成 `<Name>ControllerDoc` 元数据类 |
| `processor.class-name-suffix` | `Impl` | 生成的实现类名后缀 |
| `processor.resource-binding` | `FORM` | 标准资源入参绑定方式（`FORM` / `JSON`） |

## 5. 响应结构呈现

### 5.1 标准响应信封（`Result`）

接口声明返回 `Result`（不含 `FileResult`）时，200 响应呈现为：

```json
{
  "code": 200,
  "message": "OK",
  "value": { }
}
```

- `code`：状态码（integer）；
- `message`：响应消息（string）；
- `value`：业务数据（object）。`Result` 是非泛型接口，`value()` 静态类型为 `Object`，文档层面记为任意结构，运行时为接口返回的实际业务对象。

`components.schemas` 同时登记 `Meta` / `Pagination` / `Cache` / `Security`，并在 `components.responses` 登记统一的 `200` 响应说明。

### 5.2 文件下载（`FileResult`）

返回 `FileResult` 时 200 响应呈现为二进制流：`application/octet-stream` + `string` / `format: binary`。

### 5.3 直接返回业务对象

接口直接返回业务类型（如 `public Product get(Long id)`）时，响应 schema 即该业务对象本身，不额外套信封。

### 5.4 无 APT 元数据时的差异

5.1 与 5.2 的信封呈现由元数据驱动的接口定制器完成。未引入 APT 时：

- `Result` 响应仍按该类型反射生成结构（含 `code` / `message` / `value` 属性），但没有统一信封描述，也不会对所有 media type 强制套用；
- `FileResult` 不会被标记为二进制流。

## 6. 注释与约束编写规范

仅在引入 APT 元数据（第 4 章）时生效：

- **接口 / 方法描述**：写 Javadoc；未写时标准端点有内置文案，自定义方法为空；
- **字段说明**：DTO 字段上的 Javadoc 进入 schema 的 `description`；
- **枚举释义**：枚举常量上的 Javadoc 展开为 `可选值：A：释义；B：释义`；
- **校验约束**：DTO 字段上的 Bean Validation 注解写入 schema 对应属性；
- **标准方法覆盖**：在业务接口中重声明标准方法并写 Javadoc，开发者文案优先于内置模板。

## 7. 配置项

| 配置键 | 默认值 | 说明 |
|---|---|---|
| `web.doc.enabled` | `true` | 总开关；`false` 时不装载任何文档 Bean |
| `web.doc.merge-policy` | `MERGE_FILL` | 元数据与反射结果的合并策略：`MERGE_FILL`（以元数据为基准，反射补全元数据缺失的字段）/ `METADATA_ONLY`（只用元数据）/ `REFLECTION_ONLY`（只用反射，等价于不启用本模块） |
| `web.doc.mismatch-policy` | `WARN` | 元数据与运行时结构指纹不符时：`WARN`（沿用合并策略并告警）/ `METADATA`（强制 `METADATA_ONLY`）/ `FALLBACK`（强制 `REFLECTION_ONLY`） |
| `web.doc.server.api-prefix` | `/api` | 注入 `servers[].url` 的 API 前缀；反向代理已带前缀时设为空字符串 |

配套的框架配置：

| 配置键 | 默认值 | 说明 |
|---|---|---|
| `web.core.api-path-prefix` | `api` | 接口统一路径前缀，文档中的 `servers[].url` 应与之匹配 |
| `web.core.api-version.carrier` | `HEADER` | 版本落型；文档中的路径是否带版本段取决于此配置 |

未初始化 labzen 配置注册表时，`web-doc` 的策略项回退默认值（`MERGE_FILL` / `WARN`），自动装配照常进行。

## 8. 生产暴露与网关策略

- 文档端点由 SpringDoc 控制暴露：`springdoc.api-docs.enabled`、`springdoc.swagger-ui.enabled`；
- 建议在网关 / 反向代理层限制文档端点仅内网可达；生产可关闭 UI、保留 `/v3/api-docs` 供内部契约校验；
- 文档仅含接口结构、字段类型与描述，不含业务数据。

## 9. 常见问题

| 现象 | 原因 | 处置 |
|---|---|---|
| 文档完全没出来 | classpath 无 SpringDoc，或 `web.doc.enabled=false` | 引入 `springdoc-openapi-starter-webmvc-api`（或 UI starter），检查开关 |
| 标准端点无摘要 / 说明 | 方法被 `@Abandoned`，或接口未继承模板接口 | 移除 `@Abandoned`，或改为继承 `StandardController` / `FileController` |
| 自定义方法摘要为空 | 未写 Javadoc，或未引入 APT 元数据 | 补 Javadoc；按第 4 章引入 `web-processor` |
| 字段说明 / 枚举释义 / 校验文案缺失 | 未引入 APT 元数据 | 按第 4 章接入 |
| 启动报「检测到 web-processor 已生成的 Controller 实现产物」 | APT 产物与启动期实现并存 | `mvn clean` 后重新构建，或 `enable-startup-initialize: false` |
| 启动报「元数据版本不支持」 | `web-processor` 生成的 `SCHEMA_VERSION` 高于 `web-doc` 支持版本 | 保持 `web-processor` 与 `web-doc` 同版本 |
| 结构指纹不匹配告警 | 接口方法与元数据不一致（如更换实现方式后未重新编译） | 重新编译；或按 `mismatch-policy` 处理 |
| `servers[].url` 前缀重复 | 反向代理已带 `/api`，文档又追加一次 | 将 `web.doc.server.api-prefix` 设为空字符串 |
| `value` 在文档中是任意对象 | `Result` 非泛型，`value()` 返回 `Object` | 属预期；实际结构以接口返回的业务对象为准 |
