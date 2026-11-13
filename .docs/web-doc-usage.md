# Labzen Web API 文档自动化 · 业务方使用指南

> 面向业务应用开发者：如何零配置接入、编写可文档化的接口、理解文档呈现的响应结构，以及生产环境暴露策略。

## 0. 这是什么

Labzen Web 提供「编译期注解处理（APT）+ 运行时合并」的 API 文档方案：编译期为每个 `@LabzenController` 接口生成结构化元数据，运行期 `web-doc` 将这些元数据与 SpringDoc 反射结果合并，产出带中文描述的 OpenAPI 文档，**无需手写任何 Swagger 注解**。

核心价值：

- 接口描述、参数字段说明、枚举释义、校验约束全部从源码（接口 + Javadoc + Bean Validation 注解）自动抽取；
- 标准 CRUD / 文件接口继承模板即自动文档化（内置专业文案）；
- 文档结构（paths / schema / 描述）与运行时真实接口一致。

## 1. 响应结构约定

所有经 labzen 暴露的接口，响应体遵循统一约定，文档据此如实呈现。

### 1.1 标准响应信封（Result）

业务接口声明返回 `Result`（含 `ValueResult` 等实现）时，文档的 200 响应呈现为标准信封：

```json
{
  "code": 200,
  "message": "OK",
  "value": { }
}
```

- `code`：状态码（integer）。
- `message`：响应消息（string）。
- `value`：业务数据，任意结构（object）。`Result` 是非泛型接口，文档层面 `value` 记为任意对象；其运行时实际结构以接口返回的业务对象为准（见 1.3）。

### 1.2 文件下载（FileResult）

业务接口返回 `FileResult` 时，文档的 200 响应呈现为二进制流：

- Content-Type：`application/octet-stream`
- schema：`string` + `format: binary`

### 1.3 直接返回业务对象

业务接口直接返回业务类型（如 `public Product get(Long id)`）时，文档的响应体 schema 即该业务对象本身（字段、枚举释义、校验约束随对象带入），不额外套信封。

> 说明：无论哪种返回形式，文档均如实呈现运行时 JSON 结构；枚举字段会展开为 `enum` + 中文释义（`可选值：XXX：释义；YYY：释义`），校验注解（`@NotNull` / `@Size` / `@Min` / `@Max` / `@Pattern` 等）写入对应 schema 属性。

## 2. 三步接入

### 步骤一：引入依赖

需要三组 labzen 依赖，UI 渲染为可选依赖。

**Maven**

```xml
<!-- 1) 注解与控制器模板（StandardController / FileController / @LabzenController / @LabzenApiDoc） -->
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-api</artifactId>
</dependency>

<!-- 2) 注解处理器：编译期生成 *Impl 与 *Doc 元数据 -->
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-processor</artifactId>
  <scope>provided</scope>
</dependency>

<!-- 3) 运行时文档合并（Spring Boot 自动装配，无需 @Import） -->
<dependency>
  <groupId>cn.labzen</groupId>
  <artifactId>web-doc</artifactId>
</dependency>

<!-- 可选：UI 渲染（web-doc 已传递 springdoc API，UI 需单独引入其一） -->
<dependency>
  <groupId>org.springdoc</groupId>
  <artifactId>springdoc-openapi-starter-webmvc-ui</artifactId>
</dependency>
```

**Gradle**

```groovy
annotationProcessor 'cn.labzen:web-processor'
implementation 'cn.labzen:web-api'
implementation 'cn.labzen:web-doc'
implementation 'org.springdoc:springdoc-openapi-starter-webmvc-ui'
```

> `web-processor` 必须作为注解处理器在编译期可见：Maven 普通依赖即可（其 `META-INF/services` 自动注册）；Gradle 需用 `annotationProcessor` 配置。

### 步骤二：编写控制器接口

- 标注 `@LabzenController` 的**接口**；
- 继承 `StandardController` / `FileController` 即可获得标准 CRUD / 文件方法（自动文档化，无需注释）；
- 自定义方法按需写 Javadoc（作为接口描述来源）。

```java
@LabzenController
public interface OrderController extends StandardController<OrderRealm, OrderDto, Long> {

  /**
   * 提交订单
   */
  Result submit(OrderDto order);
}
```

### 步骤三：启动并查看

- 正常构建（`mvn compile`）：APT 自动生成 `XxxControllerImpl`（含 `@LabzenApiDoc(XxxControllerDoc.class)`）与 `XxxControllerDoc`（内嵌元数据常量）。
- 应用 classpath 含 SpringDoc 时 `web-doc` 自动装配生效。
- 启动后访问 `/v3/api-docs`（或对应 UI 页面）查看文档。

## 3. 依赖与版本兼容

| 模块 | groupId:artifactId | 说明 |
|---|---|---|
| 注解与控制器模板 | `cn.labzen:web-api` | `@LabzenController` / `@LabzenApiDoc` / 标准控制器模板 |
| 注解处理器（APT） | `cn.labzen:web-processor` | 编译期生成 `*Impl` 与 `*Doc` 元数据 |
| 运行时文档合并 | `cn.labzen:web-doc` | Spring Boot 自动装配 |
| 基础装配 | `cn.labzen:web-core` | 公共装配 |

- 版本：三者（web-api / web-processor / web-doc）须同为 `revision` 版本（当前 `1.3.0`），由根 POM 属性 `revision` 统一。
- 第三方：SpringDoc `2.8.0`（↔ Spring Boot 3.3+）；Jackson 由应用提供。

> 约束：`web-processor` 与 `web-doc` 版本须一致。若 APT 生成的元数据 `SCHEMA_VERSION` 高于当前 `web-doc` 支持版本，会被拒绝（需同步升级 web-processor 与 web-doc）。

## 4. 注释与约束编写规范

文档内容来自源码，编写时遵循以下约定即可获得完整中文文档：

- **接口 / 方法描述**：写 Javadoc。自定义方法未写 Javadoc 时描述为空；标准方法由内置目录兜底（无需注释）。
- **字段说明**：在 DTO 字段上写 Javadoc，自动进入 schema 的 `description`。
- **枚举释义**：枚举常量写 Javadoc，文档展开为 `可选值：A：释义；B：释义`。
- **校验约束**：DTO 字段上的 Bean Validation 注解（`@NotNull` / `@Size` / `@Min` / `@Max` / `@Pattern` 等）写入 schema 对应属性。
- **标准方法 override**：在定义接口中重声明标准方法并写 Javadoc，以开发者文案为准（override 优先于内置目录）。

## 5. 配置项

`web-doc` 通过 Spring 属性配置，常用可调项如下：

| 配置键 | 默认值 | 说明 |
|---|---|---|
| `web.doc.enabled` | `true` | 总开关；设为 `false` 时文档模块不装载 |
| `web.doc.merge-policy` | `MERGE_FILL` | 元数据与反射结果合并策略：`MERGE_FILL`（反射为基底，补齐缺失描述）/ `METADATA_ONLY`（以元数据为准重建）/ `REFLECTION_ONLY`（不启用本模块） |
| `web.doc.mismatch-policy` | `WARN` | APT 元数据与运行时结构指纹不符时：`WARN`（沿用合并策略，仅告警）/ `METADATA`（强制 METADATA_ONLY）/ `FALLBACK`（强制 REFLECTION_ONLY） |
| `web.doc.server.api-prefix` | `/api` | 注入 `servers[].url` 的 API 前缀；反向代理已带前缀时设为空字符串 |

> 未初始化 labzen 配置注册表时，上述策略项回退默认值 `MERGE_FILL` / `WARN`，自动装配仍正常进行。

## 6. 生产暴露与网关策略

- 文档端点由 SpringDoc 控制暴露：`springdoc.api-docs.enabled`、`springdoc.swagger-ui.enabled`（或所选 UI 的开关）。
- 建议在网关 / 反向代理层限制文档端点仅内网可达；生产环境可关闭 UI、保留 `/v3/api-docs` 供内部契约校验。
- 文档仅含接口结构、字段类型与描述，不含业务敏感数据。

## 7. 常见问题（FAQ）

- **接口描述为空**：自定义方法未写 Javadoc；或控制器未标注 `@LabzenController`（`@LabzenApiDoc` 未被生成 / 识别）。
- **文档完全没出来**：查看启动日志中 `web-doc 未启用` 的 WARN（含需引入的 SpringDoc 坐标）；`web-doc` 仅在 classpath 含 SpringDoc 时装配，也可检查 `web.doc.enabled=false`。
- **启动报元数据版本不支持**：APT 生成的 `SCHEMA_VERSION` 高于当前 `web-doc` 支持版本，需同步升级 `web-processor` 与 `web-doc` 到一致版本。
- **结构指纹不匹配告警**：控制器方法签名与 APT 元数据不一致（如手动改了实现类方法名），按 `mismatch-policy` 处理；通常无需干预。
- **返回的 `value` 在文档里是任意对象**：`Result` 是非泛型接口，`value` 静态类型为 `Object`，文档如实记为任意对象；其运行时实际结构以接口返回的业务对象为准。
