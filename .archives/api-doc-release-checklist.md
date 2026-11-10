# Labzen Web 文档自动化 · 发布清单

> 对应规划 T4.5。发布前核对模块坐标、第三方版本、兼容矩阵与发布门禁。

## 1. 模块坐标

| 模块 | groupId:artifactId | 版本 |
|---|---|---|
| 注解与控制器模板 | `cn.labzen.web:web-api` | 1.2.10 |
| 注解处理器（APT） | `cn.labzen.web:web-processor` | 1.2.10 |
| 运行时文档合并 | `cn.labzen.web:web-doc` | 1.2.10 |
| 基础装配 | `cn.labzen.web:web-core` | 1.2.10 |
| 父 POM | `cn.labzen.web:web-parent` | 1.2.10 |

> 版本由根 POM 属性 `revision` 统一（当前 `1.2.10`）。

## 2. 关键第三方版本

| 组件 | 版本 | 说明 |
|---|---|---|
| SpringDoc | `2.8.0`（BOM 属性 `springdoc.version`） | web-doc 适配其 `OperationCustomizer` / `GlobalOpenApiCustomizer` / `ModelConverter` 扩展点（`web-doc` pom 注释标注 2.8） |
| Spring Boot | 3.x（由 `labzen.spring` 管理） | 自动装配基于 Boot 3 的 `@AutoConfiguration` |
| Jackson | 应用提供（`jackson-databind` 在 web-doc 中为 `provided`） | 运行时解析元数据 JSON |

## 3. 版本兼容矩阵

| web-doc | web-processor | web-api | SpringDoc | 备注 |
|---|---|---|---|---|
| 1.2.10 | 1.2.10 | 1.2.10 | 2.8.0 | 首版联调；元数据 `SCHEMA_VERSION = 1` |

> 约束：`web-processor` 与 `web-doc` 须同为 `revision` 版本。元数据 `SCHEMA_VERSION` 由 `web-doc` 的
> `ApiDocMetadataResolver` 校验——高于支持版本会被拒绝（返回 null），旧版本进入 LEGACY 降级告警。

## 4. 发布前核对项

- [ ] `web-processor` 产物含 `META-INF/services/javax.annotation.processing.Processor`（处理器注册）。
- [ ] `web-doc` 产物含 `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`，
      且登记 `cn.labzen.web.doc.LabzenDocAutoConfiguration`。
- [ ] 三者（web-api / web-processor / web-doc）版本号一致（同 `revision`）。
- [ ] 运行 `mvn -pl web-processor,web-doc test` 全绿（web-processor 15 例 / web-doc 29 例）。
- [ ] `springdoc.version`（2.8.0）与目标 Spring Boot 兼容（SpringDoc 2.8 ↔ Boot 3.3+）。
- [ ] 发布到仓库后，业务方按「接入指南」样例可零配置跑通 `/v3/api-docs`。
- [ ] 变更元数据 JSON 契约（新增字段）时，同步维护 `ApiDocMetadataResolver` 的
      `@JsonIgnoreProperties(ignoreUnknown=true)` 与 `SCHEMA_VERSION` 策略。

## 5. 后续待办（已知局限）

- T3.3 字段级枚举释义、校验 / 约束补全尚未落地。
- T4.1 ~ T4.3 集成测试（Boot + MockMvc + UI 渲染）受 labzen-logger 在测试上下文初始化时 NPE 阻塞，
  需在可正常启动 Boot 上下文的环境补齐；当前 web-doc / web-processor 的代码级测试（纯反射 + Jackson、不启 Spring 上下文）
  已覆盖核心逻辑。
