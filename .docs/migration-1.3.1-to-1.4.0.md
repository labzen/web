# Labzen Web 1.3.1 → 1.4.0-SNAPSHOT 业务方迁移手册

> 面向已使用 Labzen Web 1.3.1 的业务应用：按本手册改造后可升级到 1.4.0-SNAPSHOT。
> 全文以「1.3.1 现状 → 1.4.0-SNAPSHOT 要求」的方式给出，每条均标注是否必须处理。

## 0. 结论摘要

1.4.0-SNAPSHOT 把 Controller 实现从「编译期生成」改为「启动期生成」，因此业务方的改造成本集中在四处：

| # | 改动项 | 是否必须 | 影响 |
|---|---|---|---|
| 1 | 移除 `web-processor` 依赖，并清理其编译产物 | 必须 | 不清理会导致应用启动终止 |
| 2 | `@LabzenController` → `@LabzenRestController` | 必须 | 1.4.0 中 `@LabzenController` 已不存在，编译失败 |
| 3 | `labzen.web.config` 中的 `processor.*` 配置迁到 `labzen.yml` 的 `web.core.controller.*` | 必须（若曾自定义） | 不迁移则沿用默认值，行为可能与原配置不符 |
| 4 | 依赖版本升到 `1.4.0-SNAPSHOT` | 必须 | — |

不需要改动的部分：`StandardController` / `SimplestController` / `FileController` 的继承方式与方法签名、`Result` 响应信封、分页、异常处理、`@Abandoned` / `@Call` / `@MappingVersion` / `@Caching` / `@Catching` / `@Crypto` / `@Monitor` / `@Threshold` / `@ResourceBody` 的用法、`web.doc.*` 与 `web.core.api-*` 等既有配置键。

---

## 1. 变更总览

| 维度 | 1.3.1 | 1.4.0-SNAPSHOT |
|---|---|---|
| Controller 标识注解 | `cn.labzen.web.api.annotation.LabzenController`（`RetentionPolicy.SOURCE`） | `cn.labzen.web.api.annotation.LabzenRestController`（`RetentionPolicy.RUNTIME`，组合 `@RestController`） |
| 实现类来源 | APT（`web-processor`）编译期生成 `XxxControllerImpl` 到 `target/generated-sources` | 启动期生成：JDK 动态代理（默认）或 ByteBuddy 子类 |
| `web-processor` 的定位 | 业务方必需依赖（`provided`） | 不进入中央仓库发布包，仅用于框架自身构建；业务方不再依赖 |
| Controller Bean 名 | 生成类类名首字母小写（如 `orderControllerImpl`） | Controller 接口简单名首字母小写（如 `orderController`） |
| 版本控制 / 资源绑定配置 | 编译期读 `labzen.web.config` 的 `processor.*`，并要求与 `labzen.yml` 的 `core.api-version.*` 保持一致 | 只读 `labzen.yml` 的 `web.core.*`，无编译期配置 |
| `@MappingVersion` / `@ResourceBody` 保留策略 | `SOURCE` / `CLASS`（编译期消费后丢弃） | `RUNTIME`（启动期从接口方法读取） |
| 文档元数据 `meta.json` / `*ControllerDoc` | APT 生成 | 不再生成（除非自行引入 `web-processor`） |
| 标准端点文档文案 | 由 APT 生成的元数据提供 | 由 `@StandardEndpoint` + `web-doc` 内置模板提供，不依赖 APT |
| 三方依赖版本 | logger 1.6.1 / tool 1.4.1 / spring 1.2.3 / springdoc 2.8.0 | 与 1.3.1 相同 |

---

## 2. 依赖改造

### 2.1 pom 对照

1.3.1：

```xml
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-api</artifactId>
  <version>1.3.1</version>
</dependency>
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-processor</artifactId>
  <version>1.3.1</version>
  <scope>provided</scope>
</dependency>
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-core</artifactId>
  <version>1.3.1</version>
</dependency>
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-doc</artifactId>
  <version>1.3.1</version>
</dependency>
```

1.4.0-SNAPSHOT：

```xml
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-api</artifactId>
  <version>1.4.0-SNAPSHOT</version>
</dependency>
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-core</artifactId>
  <version>1.4.0-SNAPSHOT</version>
</dependency>
<!-- 需要 OpenAPI 文档时引入；不需要文档可整块删除 -->
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-doc</artifactId>
  <version>1.4.0-SNAPSHOT</version>
</dependency>
```

`web-processor` 与 `annotationProcessorPaths`（若有）整块删除。

### 2.2 快照仓库

`1.4.0-SNAPSHOT` 位于 Sonatype 快照仓库，业务方需在 `pom.xml` 或 `settings.xml` 中声明：

```xml
<repository>
  <id>central-portal-snapshots</id>
  <url>https://central.sonatype.com/repository/maven-snapshots/</url>
  <releases><enabled>false</enabled></releases>
  <snapshots><enabled>true</enabled></snapshots>
</repository>
```

### 2.3 关于 `web-processor`

`web-processor` 在 1.4.0-SNAPSHOT 起不进入发布包。业务方如果仍需要 APT 产出的文档元数据（见第 8 章），只能通过内部仓库或本地源码构建获取：

```bash
mvn -B -pl web-processor -am install -DskipTests
```

注意：一旦 classpath 上出现 APT 产物，必须同时关闭启动期实现（`web.core.controller.enable-startup-initialize=false`），否则启动终止，详见第 4 章。

---

## 3. 注解替换

### 3.1 替换规则

```java
// 1.3.1
@LabzenController
@RequestMapping("/order")
public interface OrderController extends StandardController<OrderService, OrderDto, Long> {
}

// 1.4.0-SNAPSHOT
@LabzenRestController
@RequestMapping("/order")
public interface OrderController extends StandardController<OrderService, OrderDto, Long> {
}
```

- 注解全名：`cn.labzen.web.api.annotation.LabzenRestController`。
- 类级 `@RequestMapping("/order")`、方法级 `@PostMapping` 等写法不变，启动期会从接口上读取并与类级路径合并。

### 3.2 注解语义差异

| 项 | `@LabzenController`（1.3.1） | `@LabzenRestController`（1.4.0-SNAPSHOT） |
|---|---|---|
| 保留策略 | `SOURCE`，仅编译期可见 | `RUNTIME`，启动期扫描与映射解析依赖它 |
| 是否组合 `@RestController` | 否 | 是（接口即具备 Spring Controller 语义） |
| 属性 | 无 | `serviceBeanName`（默认 `""`） |
| 必需前提 | 无强制要求 | 必须继承 `cn.labzen.web.api.controller.LabzenController` 的子接口 |

### 3.3 业务服务存在多个 Bean 时

接口继承链只能解析出服务**类型**。同一类型在容器中存在多个 Bean 时，1.4.0 通过注解属性指定：

```java
@LabzenRestController(serviceBeanName = "orderServiceForWeb")
public interface OrderController extends StandardController<OrderService, OrderDto, Long> {
}
```

1.3.1 的服务注入发生在 APT 生成的实现类内部；1.4.0 统一由 `serviceBeanName` 表达，未指定时按类型解析，类型下存在多个 Bean 会在调用时抛出「业务服务类型在容器中存在多个 Bean」。

### 3.4 未继承模板接口的情况

1.4.0 要求 Controller 接口必须能解析出业务服务类型，即必须继承：

- `StandardController<BS, RB, ID>`，或
- `SimplestController<BS>`

`FileController<RB>` 属增量能力，不能单独使用。若 1.3.1 中存在「直接标注 `@LabzenController` 但未继承任何模板」的接口，升级后启动会抛出契约异常（见 6.3）。

---

## 4. 清理编译期产物（必做）

### 4.1 冲突检测机制

启动前预检会扫描 classpath：

- 主判据：`META-INF/labzen/*.meta.json`（编译期元数据的独有产物）
- 辅判据：`web.core.controller.scan-packages` 指定包下以 `ControllerDoc.class` 结尾的类

命中任一判据且 `web.core.controller.enable-startup-initialize=true` 时，应用**启动终止**，日志内容形如：

```
检测到 web-processor 已生成的 Controller 实现产物（N 项）：<产物清单>。当前 web.core.controller.enable-startup-initialize=true，编译期与启动期两套实现会映射同一 URL，启动终止。请移除业务方构建中的 web-processor 条目并清理残留产物，或将 enable-startup-initialize 置为 false。
```

### 4.2 清理步骤

```bash
# Maven
mvn clean

# 同时清理 IDE 产物：IntelliJ IDEA → Build → Rebuild Project
# 确认以下内容已不存在：
#   target/generated-sources/annotations/**/*ControllerImpl.java
#   target/classes/META-INF/labzen/*.meta.json
#   target/classes/**/*ControllerDoc.class
```

删除依赖后若未执行 `clean`，`target/classes` 中残留的 `.meta.json` 仍会触发上述终止。

---

## 5. 配置迁移

### 5.1 `labzen.web.config` → `labzen.yml`

1.3.1 的 `labzen.web.config` 是 APT 读取的编译期配置（键前缀 `processor.`）。1.4.0 对应语义全部落在运行时配置 `labzen.yml`（命名空间 `web.`）：

| 1.3.1（`labzen.web.config`） | 1.4.0-SNAPSHOT（`labzen.yml`） | 默认值 | 说明 |
|---|---|---|---|
| `processor.class-name-suffix` | `web.core.controller.implement-class-suffix` | `Impl` | 仅 `SUBCLASS` 模式使用 |
| `processor.api-version.carrier` | `web.core.api-version.carrier` | `HEADER` | `URI` / `HEADER` / `PARAMETER` / `DISABLE` |
| `processor.api-version.prefix` | `web.core.api-version.prefix` | `v` | `URI` 方式下的前缀文本 |
| `processor.api-version.based` | `web.core.controller.version.base` | `1` | 未标注 `@MappingVersion` 时的版本号 |
| `processor.api-version.header-vnd` | `web.core.controller.version.header-vnd` | `app` | `HEADER` 方式下的 vnd 名称 |
| `processor.api-version.parameter-name` | `web.core.controller.version.param` | `version` | `PARAMETER` 方式下的参数名 |
| `processor.resource-binding` | `web.core.controller.resource-binding` | `FORM` | `FORM` / `JSON` |
| `processor.resource-body.empty` | 无对应键 | — | 运行期语义固定，见 7.2 |
| `processor.doc.enabled` | 无对应键 | — | 仅 APT 路径使用 |

迁移完成后，`labzen.web.config` 可以删除。

### 5.2 版本控制开关的写法变化

1.3.1 关闭版本控制：`processor.api-version.carrier=DISABLE` + `web.core.api-version.carrier=DISABLE` 两处一致。

1.4.0 只需一处：

```yaml
web:
  core:
    controller:
      version:
        enable: false
```

或用 `web.core.api-version.carrier: DISABLE`，两者等价。

### 5.3 1.4.0 新增的运行时配置（完整清单）

| 配置键 | 默认值 | 说明 |
|---|---|---|
| `web.core.controller.enable-startup-initialize` | `true` | 是否在启动期生成 Controller 实现物 |
| `web.core.controller.implement-mode` | `PROXY` | `PROXY`（JDK 动态代理）/ `SUBCLASS`（ByteBuddy 子类） |
| `web.core.controller.implement-class-suffix` | `Impl` | `SUBCLASS` 模式下的类名后缀 |
| `web.core.controller.scan-packages` | 空 | 逗号分隔的扫描包；留空时以 `@SpringBootApplication` 所在包为根 |
| `web.core.controller.dump-generated-class` | `false` | 导出实现物字节码 / 契约到 `target/labzen-generated` |
| `web.core.controller.strict-validation` | `true` | 接口建模失败时是否终止启动；`false` 时告警并跳过 |
| `web.core.controller.resource-binding` | `FORM` | 标准资源入参绑定方式 |
| `web.core.controller.version.enable` | `true` | 是否启用 API 版本控制 |
| `web.core.controller.version.base` | `1` | 默认版本号 |
| `web.core.controller.version.header-vnd` | `app` | `HEADER` 方式下 vnd 名称 |
| `web.core.controller.version.param` | `version` | `PARAMETER` 方式下参数名 |

### 5.4 典型配置片段

```yaml
web:
  core:
    api-version:
      carrier: HEADER
      prefix: v
    api-path-prefix: api
    controller:
      # Controller 接口不在应用主包下时显式声明
      # scan-packages: com.example.order.api,com.example.user.api
      resource-binding: JSON
      version:
        enable: true
        base: 1
        header-vnd: app
  doc:
    enabled: true
    merge-policy: MERGE_FILL
    mismatch-policy: WARN
    server:
      api-prefix: /api
```

### 5.5 扫描包配置的取舍

默认以应用主类所在包为扫描根。以下情况必须显式配置 `scan-packages`：

- Controller 接口放在独立模块（如 `com.example.order.api`），而主类在 `com.example.order.app`；
- 多模块聚合部署，接口分散在多个顶层包。

未配置且无法确定主包时，日志给出：

```
未配置扫描包且无法确定应用主包，跳过 Controller 接口的启动期实现
```

此时应用能启动，但所有接口 404。

---

## 6. 接口到实现的生成方式

### 6.1 产物形态

| 项 | 1.3.1 | 1.4.0-SNAPSHOT |
|---|---|---|
| 产物 | `XxxControllerImpl` 源文件，编译进 `target/generated-sources` | 运行时对象，不落地源码 |
| 默认实现 | 生成的类 `implements XxxController` | JDK 动态代理，代理实现 `XxxController` 接口 |
| Bean 名 | 生成类类名首字母小写 | Controller 接口简单名首字母小写 |
| 注解复制 | 生成类复制接口上的 Spring 注解 | 不复制注解，映射解析时直接从接口方法读取 |

若业务代码中按 Bean 名注入 Controller（如 `@Qualifier("orderControllerImpl")`），需同步改为接口简单名首字母小写（`orderController`）。

### 6.2 方法分派规则

代理/子类收到调用后，从契约找到目标业务服务与方法，规则按顺序：

1. `@Call(target = X.class, method = "y")`：调用 `X#y`，`X` 从容器解析；
2. 未标注 `@Call`：调用继承链解析出的 `BS` 类型的同名方法；
3. 方法查找顺序：同名 + 接口方法参数类型精确匹配 → 同名 + 实参可赋值匹配 → 同名 + 参数个数唯一匹配；
4. 全部失败抛出：

```
业务服务上不存在可调用的目标方法：<目标类>#<方法名>，来源接口：<接口名>
```

业务服务在首次调用时从容器解析并缓存，不影响启动期实例化顺序。

### 6.3 契约校验（`strict-validation`）

每个 `@LabzenRestController` 接口在启动期必须通过建模，失败原因与文案：

| 失败原因 | 报错文案 |
|---|---|
| 标注在类上而不是接口上 | `标注 @LabzenRestController 的类型必须是接口：<类型>` |
| 未继承 `LabzenController` 子接口 | `标注 @LabzenRestController 的接口必须继承 LabzenController 子接口：<接口>` |
| 无法解析业务服务类型 | `无法从继承链解析业务服务类型（BS），请继承 StandardController<BS, RB, ID> 或 SimplestController<BS>：<接口>` |
| 接口上没有任何带请求映射的抽象方法 | `接口未声明任何带请求映射注解的端点：<接口>` |

`web.core.controller.strict-validation=true`（默认）时上述异常直接终止启动；置为 `false` 时降级为 WARN 并跳过该接口（该接口全部 404）。

另外两类**非致命**告警：

- Bean 名被占用：`Bean 名 [xxx] 已被占用，跳过 Controller 接口的启动期实现：<接口>`；
- 单个接口实现失败：`Controller 接口实现失败，已跳过：<接口>`（附堆栈 cause）。

### 6.4 端点注册规则

| 规则 | 说明 |
|---|---|
| 路径合并 | 类级（接口上的）`@RequestMapping` 与方法级映射合并 |
| API 前缀 | `web.core.api-path-prefix`（默认 `api`）前置在最外层，最终形如 `/api/order` |
| 版本落型 | 按 `web.core.api-version.carrier` 落到路径前缀、`produces` 或查询参数 |
| `@Abandoned` | 不注册映射，请求以 404 结束 |
| `GET` + `@ResourceBody` | 仍按表单绑定，并输出 WARN：`GET 端点不存在请求体，@ResourceBody 参数按表单绑定处理：<类>#<方法>` |
| 空映射 | 无路径的映射归一为 `""` 与 `/` 两种匹配 |
| 普通 Controller | 使用 `@RestController` / `@Controller` 的常规类仍按 Spring 原生规则注册，不受本机制影响 |

### 6.5 排查产物

```yaml
web:
  core:
    controller:
      dump-generated-class: true
```

启动后在 `target/labzen-generated` 得到：

- `PROXY` 模式：`<beanName>.json`，接口契约 JSON（interface / beanName / service / endpoints，含每个端点的参数类型、是否 `@Abandoned`、`@Call` 目标）；
- `SUBCLASS` 模式：`<生成类全名>.class` 字节码文件。

用于确认「接口方法最终被映射成什么 URL、调用了哪个服务方法」。

---

## 7. 请求绑定行为

### 7.1 `@ResourceBody` 的绑定时机

| 项 | 1.3.1 | 1.4.0-SNAPSHOT |
|---|---|---|
| 决策时机 | 编译期，`FORM` 生成 `@ModelAttribute`，`JSON` 生成 `@RequestBody` | 运行期，由 `ResourceBodyArgumentResolver` 决定 |
| 配置来源 | `labzen.web.config` 的 `processor.resource-binding` | `labzen.yml` 的 `web.core.controller.resource-binding` |
| 切换成本 | 需重新编译 | 改配置后重启即可 |
| 显式 Spring 绑定注解 | 优先 | 优先（`@RequestBody` / `@ModelAttribute` / `@RequestParam` / `@PathVariable` 任一存在时不接管） |
| 绑定、校验、`BindingResult` | Spring 原生 | Spring 原生（委托 `ServletModelAttributeMethodProcessor` / `RequestResponseBodyMethodProcessor`） |

### 7.2 `JSON` 模式下的行为边界

- 仅 `POST` / `PUT` / `PATCH` 使用请求体绑定；
- `GET` / `HEAD` / `OPTIONS` / `DELETE` 即使配置为 `JSON` 也按表单绑定处理；
- 空请求体按 400 处理。1.3.1 中 `processor.resource-body.empty=ALLOW`（空体以空实例兜底）在 1.4.0 无对应开关，若业务曾依赖该行为，需在接口上显式改用 `@RequestBody(required = false)` + 自行兜底。

---

## 8. 文档能力（`web-doc`）

### 8.1 不引入 APT 时仍保留的能力

| 能力 | 说明 |
|---|---|
| 接口结构 | 由 SpringDoc 反射得到，路径、方法、参数、请求体结构均正确 |
| 标准端点文案 | 接口方法上的 `@StandardEndpoint` + 内置模板提供摘要、说明、成功响应描述与参数说明 |
| `servers[].url` | 按 context-path + API 前缀修正 |
| `Meta` / `Pagination` / `Cache` / `Security` 组件 | 全局定制器登记进 `components.schemas`，并登记统一 `200` 响应说明 |

`@StandardEndpoint` 覆盖的端点类型（`StandardEndpointKind`）：

| 取值 | 默认摘要 | 覆盖接口 |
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

业务方在重声明的方法上显式写的 OpenAPI 注解优先于内置模板，模板只填充仍为空的字段。

### 8.2 不引入 APT 时失去的能力

以下内容来自 APT 元数据，1.4.0-SNAPSHOT 默认不再产出：

- 自定义方法的 Javadoc（摘要、说明）；
- DTO 字段 Javadoc → schema `description`；
- 枚举常量 Javadoc → `可选值：A：释义；B：释义`；
- Bean Validation 约束 → schema 属性（`NotNull` / `Size` / `Min` / `Max` / `Pattern` 等的中文呈现）；
- `Result` 响应信封的统一呈现与 `FileResult` 的二进制流标记（无元数据时按类型反射产出结构，不再强制套用信封）。

### 8.3 需要完整文档时的两条路径

**路径 A（推荐给文档要求高的项目）**：从内部仓库获取 `web-processor`（或按 2.3 在本地源码构建后 `install`），并关闭启动期实现。

```xml
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-processor</artifactId>
  <version>1.4.0-SNAPSHOT</version>
  <scope>provided</scope>
</dependency>
```

```yaml
web:
  core:
    controller:
      enable-startup-initialize: false
```

此时 Controller 由 APT 生成的实现类承担（与 1.3.1 一致），文档元数据完整。注意该模式与启动期实现互斥，不能同时开启。

**路径 B**：接受文档降级，只保留 8.1 的能力。适合内部服务、文档要求不高的场景。

### 8.4 `web-doc` 配置不变

| 配置键 | 默认值 | 说明 |
|---|---|---|
| `web.doc.enabled` | `true` | 总开关 |
| `web.doc.merge-policy` | `MERGE_FILL` | 元数据与反射的合并策略 |
| `web.doc.mismatch-policy` | `WARN` | 结构指纹不匹配时的处理策略 |
| `web.doc.server.api-prefix` | `/api` | `servers[].url` 的 API 前缀 |

---

## 9. API 日志

`web.core.log.*` 全部配置项与语义不变，请求/响应日志不依赖 APT。

依赖 APT 元数据的只有**增强信息**：接口标题、方法别名等。当 classpath 上没有任何 `*.meta.json` 且 `web.core.log.enabled=true` 时，启动日志给出一次提示：

```
未发现 Controller 元数据文件（META-INF/labzen/*.meta.json）：接口标题、方法别名等增强信息不参与 API 日志，请求与响应基础日志不受影响
```

需要增强信息时，按 8.3 的路径 A 引入 `web-processor`（此时本就关闭了启动期实现）。

---

## 10. 验证清单

### 10.1 启动日志关键行

| 日志内容 | 期望 |
|---|---|
| `系统 API 请求路径统一前缀为：'/api'` | 出现（若配置了前缀） |
| `已完成 N 个 Controller 接口的启动期实现，扫描包：...` | N 与业务接口数一致 |
| `web-doc 已装配：检测到 SpringDoc，mismatch-policy=..., merge-policy=...` | 引入 `web-doc` 时出现 |
| `未发现 Controller 元数据文件...` | 仅在开启 API 日志且无 APT 产物时出现，属正常提示 |
| 任何 `Controller 接口建模失败` / `启动终止` | 异常，按第 6 章排查 |

### 10.2 接口冒烟

1. 任选一个 `StandardController` 子接口，依次验证 `POST` 创建、`GET /{id}` 详情、`GET` 列表、`PUT /{id}` 修改、`DELETE /{id}` 删除；
2. 若启用了版本控制（`carrier=HEADER`，默认），请求需带 `Accept: application/vnd.app.v1+json`；
3. 若 `resource-binding=JSON`，创建/修改接口用 `Content-Type: application/json`，列表查询仍走查询参数；
4. 带 `@Abandoned` 的方法应返回 404；
5. `/v3/api-docs` 可访问，`paths` 与实际 URL 一致。

---

## 11. 常见问题

| 现象 | 原因 | 处置 |
|---|---|---|
| 编译报错 `找不到符号: 类 LabzenController` | 注解已被移除 | 改为 `@LabzenRestController` |
| 编译报错 `找不到符号: 类 LabzenRestController` | 依赖版本仍是 1.3.1 | 升级 `web-api` 到 `1.4.0-SNAPSHOT` |
| 启动报「检测到 web-processor 已生成的 Controller 实现产物」 | `target` 中残留 APT 产物 | `mvn clean` + IDE Rebuild；或临时 `enable-startup-initialize=false` |
| 启动报「无法从继承链解析业务服务类型（BS）」 | 接口未继承 `StandardController` / `SimplestController` | 改为继承模板接口 |
| 启动报「接口未声明任何带请求映射注解的端点」 | 接口只有常量或 default 方法 | 至少声明一个带 `@xxxMapping` 的抽象方法 |
| 启动正常但接口全部 404 | 扫描包不含接口所在包 | 配置 `web.core.controller.scan-packages` |
| 单个接口 404，日志有「Bean 名被占用」 | 接口简单名首字母小写与已有 Bean 冲突 | 重命名接口或排查同名 Bean |
| 调用报「业务服务未在容器中注册」 | `BS` 泛型实参对应的服务不是 Spring Bean | 补 `@Service` 等注册注解 |
| 调用报「业务服务类型在容器中存在多个 Bean」 | 同类型多实现 | 用 `@LabzenRestController(serviceBeanName = "...")` 指定 |
| 调用报「业务服务上不存在可调用的目标方法」 | 服务缺同名方法 | 补方法或用 `@Call(target=..., method=...)` 指定 |
| 文档缺字段说明与枚举释义 | 未引入 APT | 见 8.3 路径 A，或接受降级 |
| 请求体 JSON 传 `null` 到基本类型字段报 400 | `web.request.fail-on-null-for-primitives=true` | 按需关闭该配置 |

---

## 12. 回滚

1. `pom.xml` 依赖版本改回 `1.3.1`，恢复 `web-processor` 依赖；
2. 注解改回 `@LabzenController`；
3. 恢复 `labzen.web.config`（如有自定义项）；
4. `mvn clean` 后重新编译，确认 `target/generated-sources` 重新生成实现类。

回滚不需要清理数据库或外部资源，两版之间无持久化结构变化。
