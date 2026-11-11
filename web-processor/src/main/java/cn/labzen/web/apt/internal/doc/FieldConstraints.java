package cn.labzen.web.apt.internal.doc;

/**
 * APT 文档模型：字段的校验 / 约束（由 Bean Validation 注解泛型读取，不依赖具体校验框架）。
 * <p>
 * 仅收集显式声明的约束；未声明的字段对应值保持 {@code null}。映射规则：
 * {@code @NotNull / @NotBlank / @NotEmpty} → {@code required}；
 * {@code @Size(min/max)} → {@code minLength / maxLength}；
 * {@code @Min / @Max} → {@code minimum / maximum}；
 * {@code @Pattern(regexp)} → {@code pattern}。
 */
public record FieldConstraints(
    Boolean required,
    Integer minLength,
    Integer maxLength,
    Double minimum,
    Double maximum,
    String pattern
) {
}
