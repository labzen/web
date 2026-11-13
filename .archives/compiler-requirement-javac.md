# web-processor 必须使用 javac 编译器的原因

## 问题表现

使用 web-processor 的项目，在 IDEA 中 `Build → Build Project` 或使用 Eclipse JDT 编译器（ECJ）编译时，
编译过程不报错，但启动项目后某些类的方法体中包含：

```java
throw new Error("Unresolved compilation problem: \n\t... cannot be resolved\n");
```

`mvn clean compile` 后检查 `.class` 文件，会发现大量类受到污染。

## 根因分析

### 1. ECJ 与 javac 的编译轮次差异

JSR 269（注解处理 API）只规定了处理器通过 `Filer.createSourceFile()` 生成文件，
但**未规定生成的文件何时被编译**。不同编译器实现不同：

| 编译器 | 行为 |
|--------|------|
| **javac** | 保守：生成的文件排队，**下一轮**才编译 |
| **ECJ / IntelliJ 编译器** | 激进：生成的文件**同轮**内立即尝试编译 |

javac 的多轮次机制天然安全——所有依赖类型在前几轮已完成编译，
下一轮编译生成的文件时可以正确解析所有引用。

ECJ 的同轮编译在大多数场景下更高效，但当 web-processor 生成的代码引用了
**尚未在本轮完成编译的类型**时，就会出现灾难性的级联 stub。

### 2. web-processor 的独特处境

web-processor 生成的 Controller 实现类会委托调用业务 Service 层的方法，
而 Service 层的方法参数通常是项目中的领域对象（DTO、Entity 等）。

这些领域对象往往依赖**其他注解处理器**（如 Lombok、MapStruct 等）进行增强——
例如通过 Lombok 生成 `getter`/`setter`/`equals`/`hashCode`/`toString`，
或通过其他处理器生成辅助代码。

这意味着 web-processor 生成代码的**间接依赖链**比大多数注解处理器更深：

```
生成的 ControllerImpl
  → 调用 Service 方法
    → 参数是 DTO/Entity
      → DTO/Entity 依赖 Lombok 等处理器的产物
        → DTO/Entity 继承基类（如 MyBatis-Flex 的 BaseModel）
```

在 ECJ 的同轮编译中，这些间接依赖的类型可能尚未完成**所有注解处理器的处理**，
导致方法（如 Lombok 生成的 `toString()`）无法解析 → 产生 stub。

### 3. 为什么其他 APT 通常不要求 javac

大多数注解处理器生成的代码具有**浅层依赖**：

- **不生成新文件的处理器**（如 Lombok）：直接修改已有类的 AST，不产生跨文件依赖
- **生成 Mapper/Table 辅助类的处理器**（如 MapStruct、MyBatis-Flex）：生成的代码只引用简单 POJO，
  不涉及深层继承链

web-processor 的生成的代码需要"穿过 Service 层 → 到达业务 DTO → 再经过其他处理器的增强"，
这条依赖链路是它独有的特征，也是它与 ECJ 不兼容的根本原因。

### 4. ECJ 的 proceedOnError 机制

ECJ 和 IntelliJ 编译器在默认配置下，遇到编译错误不会中止整个编译，
而是将错误类的方法体替换为 `throw new Error("Unresolved compilation problem")` 的占位字节码（stub）。
这会导致：

```
某个底层类编译出错 → 变 stub
  → 依赖它的类编译时看到 stub → 级联变 stub
  → 大量类被污染
```

一个问题源头的 stub 会级联污染整个编译产物。

## 消费方编译配置

### 1. 显式声明注解处理器顺序（首要措施）

在项目 `parent/pom.xml` 的 `maven-compiler-plugin` 中通过 `annotationProcessorPaths` 声明处理器。
其声明顺序即 javac 的处理器发现顺序，Lombok 必须排在 `web-processor` 之前：

```xml
<plugin>
  <groupId>org.apache.maven.plugins</groupId>
  <artifactId>maven-compiler-plugin</artifactId>
  <configuration>
    <compilerId>javac</compilerId>
    <parameters>true</parameters>
    <annotationProcessorPaths>
      <path>
        <groupId>org.projectlombok</groupId>
        <artifactId>lombok</artifactId>
        <version>${lombok.version}</version>
      </path>
      <!-- 使用 MapStruct 时，binding 排在 MapStruct 之前 -->
      <path>
        <groupId>org.projectlombok</groupId>
        <artifactId>lombok-mapstruct-binding</artifactId>
        <version>${lombok-mapstruct-binding.version}</version>
      </path>
      <path>
        <groupId>org.mapstruct</groupId>
        <artifactId>mapstruct-processor</artifactId>
        <version>${mapstruct.version}</version>
      </path>
      <path>
        <groupId>cn.labzen</groupId>
        <artifactId>web-processor</artifactId>
        <version>${labzen.web.version}</version>
      </path>
    </annotationProcessorPaths>
  </configuration>
</plugin>
```

`annotationProcessorPaths` 隔离处理器 classpath，业务方运行期依赖中不会混入 `web-processor`
及其编译期依赖；显式顺序保证 Lombok 完成 AST 变换后，`web-processor` 才解析业务类型符号。

### 2. IntelliJ IDEA 配置

`Settings → Build, Execution, Deployment → Compiler → Java Compiler`

- **Use compiler**：选择 `Javac`
- 使用 `Delegate build to Maven` 时，处理器顺序以 `annotationProcessorPaths` 的声明顺序为准

### 3. Eclipse IDE 配置

ECJ 与 web-processor 不兼容，使用 `Run → Run Configurations → Maven Build` 执行 `compile` 目标。

### 4. 兜底手段：forceLegacyJavacApi

构建链无法使用 `annotationProcessorPaths` 时，可在 `maven-compiler-plugin` 中加入：

```xml
<forceLegacyJavacApi>true</forceLegacyJavacApi>
```

该参数让 maven-compiler-plugin 绕开 JSR-199 `JavacTask` 的进程内编译入口，改用
`com.sun.tools.javac.Main`。它只作用于 Maven 发起的编译（含 IDEA 委托给 Maven 的构建），
不影响 IDEA JPS 自身的编译器。legacy 入口经 plexus 捕获诊断流，部分编译警告不会显示，
排查其它问题时缺少线索，因此仅作为兜底。

### 5. 编译参数

| 参数 | 作用 |
|------|------|
| `-Alabzen.web.config=<dir>` | 指定 `labzen.web.config` 所在目录；未指定时从当前工作目录向上查找含 `pom.xml` 的模块根与项目根 |
| `-Alabzen.web.processor.dump=true` | 把生成的源码副本写入 `target/labzen-dump/`，便于排查 |

## 注意事项

1. `web-processor` 通过标准 `META-INF/services/javax.annotation.processing.Processor` 注册，
   processor path 上只增加 `LabzenWebProcessor` 一个处理器。
2. 处理器不声明已处理任何注解，不占用 Lombok、MapStruct 的注解轮次；`init` 阶段不访问
   Filer、Elements 或 Types，跨轮只保留类型全限定名。
3. 生成代码会穿过 Service 层引用业务 DTO，DTO 上的 Lombok 增强产物必须在解析前就绪，
   因此处理器顺序与 javac 编译器选择都是必要条件。
4. `mvn compile` 命令行默认使用 javac，仍需要 `annotationProcessorPaths` 固定处理器顺序。
5. 此配置仅影响编译阶段，对运行时行为无影响。
6. JDK 23+ 可能移除旧版 javac API，`forceLegacyJavacApi` 需跟踪 Maven Compiler Plugin 的兼容性说明。

## 历史记录

- 2026-06-23：确认根因（ECJ 同轮编译 + proceedOnError 级联 stub），采用 javac 方案
- 2026-06-22：初步怀疑 processor 状态污染（已修复 `processedControllers`、`parsedMethods` 等清理问题）
- 2026-06-16：首次发现 `Unresolved compilation problem` 问题
