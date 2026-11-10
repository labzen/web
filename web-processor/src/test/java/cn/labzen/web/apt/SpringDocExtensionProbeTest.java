package cn.labzen.web.apt;

import io.swagger.v3.core.converter.ModelConverter;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springdoc.core.converters.ModelConverterRegistrar;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.customizers.ServerBaseUrlCustomizer;

import java.lang.reflect.Constructor;
import java.util.List;

/**
 * T0.4 门禁验证：核对 SpringDoc 2.x 扩展点的包名与拼写，并确认 {@code ModelConverter} 的真实注册机制。
 * <p>
 * 关键发现：SpringDoc 2.8 已无 {@code org.springdoc.core.converters.ModelConverters} 中央注册单例，
 * 旧方案 {@code ModelConverters.getInstance().addConverter()} 不再成立。转换器 SPI 实为
 * {@code io.swagger.v3.core.converter.ModelConverter}（来自 swagger-core），并由
 * {@code ModelConverterRegistrar} 收集所有 {@code ModelConverter} 类型的 Spring Bean 自动注册。
 */
public class SpringDocExtensionProbeTest {

  @Test
  public void customizerPackagesAndSpelling() {
    Assertions.assertEquals("org.springdoc.core.customizers", OperationCustomizer.class.getPackageName());
    Assertions.assertEquals("org.springdoc.core.customizers", GlobalOpenApiCustomizer.class.getPackageName());
    Assertions.assertEquals("org.springdoc.core.customizers", ServerBaseUrlCustomizer.class.getPackageName());
  }

  @Test
  public void modelConverterSpiIsSwaggerCoreAndAutoRegisteredViaBeans() throws Exception {
    // SPI 接口位于 swagger-core，而非 swagger-models，亦非 springdoc 旧版单例
    Assertions.assertEquals("io.swagger.v3.core.converter", ModelConverter.class.getPackageName());

    // SpringDoc 2.8 通过 ModelConverterRegistrar 收集所有 ModelConverter Spring Bean 自动注册
    Constructor<ModelConverterRegistrar> ctor = ModelConverterRegistrar.class.getConstructor(
        List.class, org.springdoc.core.properties.SpringDocConfigProperties.class);
    Assertions.assertNotNull(ctor,
        "ModelConverterRegistrar 接受 List<ModelConverter> 与配置，确认 Bean 式注册：web-doc 只需声明一个 ModelConverter Bean");
  }
}
