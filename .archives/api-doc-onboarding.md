# Labzen Web API 文档自动化 · 业务方接入指南

> 对应规划 T4.4。适用于从零接入文档自动化的业务应用。

## 0. 概览

Labzen Web 提供「编译期注解处理（APT）+ 运行时合并」的 API 文档方案：编译期为每个 `@LabzenController`
接口生成结构化元数据（`*Impl` 实现类 + `*Doc` 元数据常量），运行期 `web-doc` 将这些元数据与 SpringDoc
反射结果合并，产出带中文描述的 OpenAPI 文档，**无需手写 Swagger 注解**。

## 1. 能力边界

- 仅对标注 `@LabzenController` 的接口生效（含其 `*Impl` 实现类）。
- 继承 `StandardController` / `FileController` 的标准 CRUD / 文件方法**自动文档化**（内置专业文案，开发者无需注释）。
- 自定义方法通过方法 Javadoc 自动抽取描述；未写注释则为空描述。
- 标准方法若开发者在定义接口中**重声明并写 Javadoc**，以开发者文案为准（override 优先）。
- 枚举常量释义与字段校验 / 约束（`@NotNull` / `@Size` / `@Min` / `@Max` / `@Pattern` 等）会写入
  OpenAPI schema 的 `enum` 与相应校验属性。

## 2. 依赖引入

需要三组 labzen 显式依赖，UI 渲染为可选依赖。

### Maven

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

### Gradle

```groovy
annotationProcessor 'cn.labzen:web-processor'
implementation 'cn.labzen:web-api'
implementation 'cn.labzen:web-doc'
implementation 'org.springdoc:springdoc-openapi-starter-webmvc-ui'
```

> 注意：`web-processor` 必须作为**注解处理器**在编译期可见。Maven 普通依赖即可（其
> `META-INF/services/javax.annotation.processing.Processor` 自动注册）；Gradle 需用 `annotationProcessor` 配置。

## 3. 接入步骤

1. 编写控制器接口，继承 `StandardController` / `FileController` 或直接定义方法，标注 `@LabzenController`；
   自定义方法按需写 Javadoc。
2. 正常 `mvn compile`：APT 自动生成 `XxxControllerImpl`（含 `@LabzenApiDoc(XxxControllerDoc.class)` 元数据引用）
   与 `XxxControllerDoc`（内嵌 JSON 常量）。
3. 引入 `web-doc`（已自动装配，无需额外配置）；应用 classpath 含 SpringDoc 时即生效。
4. 启动应用，访问 `/v3/api-docs` 或对应 UI 页面查看文档。

## 4. 配置项

| 配置键 | 默认值 | 读取来源 | 说明 |
|---|---|---|---|
| `web.doc.enabled` | `true` | Spring 属性（`@ConditionalOnProperty`） | 总开关；设为 `false` 时 `LabzenDocAutoConfiguration` 不装载 |
| `web.doc.merge-policy` | `MERGE_FILL` | `@Configured` 的 `meta.WebDocConfiguration` | 元数据与反射结果合并策略：`MERGE_FILL`（反射为基底，补齐缺失描述）/ `METADATA_ONLY`（以元数据为准重建）/ `REFLECTION_ONLY`（不启用本模块） |
| `web.doc.mismatch-policy` | `WARN` | `@Configured` 的 `meta.WebDocConfiguration` | APT 元数据与运行时结构指纹不符时的处理：`WARN`（沿用 merge-policy，仅告警）/ `METADATA`（强制 METADATA_ONLY）/ `FALLBACK`（强制 REFLECTION_ONLY） |
| `web.doc.server.api-prefix` | `/api` | Spring `Environment` | 注入 `servers[].url` 的 API 前缀；反向代理已带前缀时设为空字符串 |

> `merge-policy` / `mismatch-policy` 由 `WebDocMeta` 声明的包路径纳入 labzen 配置注册表读取；
> 注册表未初始化时 `WebDocProperties` 回退默认值 `MERGE_FILL` / `WARN`（自动装配仍正常进行）。
>
> 自动配置类与各 SpringDoc 定制器位于 `cn.labzen.web.doc.spring` 包；配置接口 `WebDocConfiguration` 与组件声明
> `WebDocMeta` 位于 `cn.labzen.web.doc.meta` 包。

## 5. 生产暴露策略

- `/v3/api-docs` 与 UI 由 SpringDoc 控制暴露：`springdoc.api-docs.enabled`、`springdoc.swagger-ui.enabled`
  （或所选用 UI 的开关）。
- 建议在网关 / 反向代理层限制文档端点仅内网可达；生产环境可关闭 UI、保留 `/v3/api-docs` 供内部契约校验。
- 文档仅含接口结构、字段类型与描述，不含业务敏感数据。

## 6. 常见问题（FAQ）

- **接口描述为空**：自定义方法未写 Javadoc；或控制器未标注 `@LabzenController`（`@LabzenApiDoc` 未被生成 / 识别）。
- **标准方法没有描述**：通常不应发生（内置目录兜底）；若出现，检查是否在定义接口重声明了该方法却未提供 Javadoc
  （此时仍走目录）或重声明且写了注释（此时以开发者为准）。
- **文档完全没出来**：查看启动日志中 `web-doc 未启用` 的 WARN 提示（含需引入的 SpringDoc 坐标）；
  `web-doc` 仅在 classpath 含 SpringDoc 时装配，也可检查 `web.doc.enabled=false`。
- **启动报元数据版本不支持**：APT 生成的 `SCHEMA_VERSION` 高于当前 `web-doc` 支持版本，需同步升级
  `web-processor` 与 `web-doc` 到一致版本。
- **结构指纹不匹配告警**：控制器方法签名与 APT 元数据不一致（如手动改了实现类方法名），按 `mismatch-policy` 处理；
  通常无需干预。
