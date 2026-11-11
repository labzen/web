package cn.labzen.web.doc.realapi;

import org.springframework.boot.autoconfigure.SpringBootApplication;

/**
 * 真实业务接入模拟的测试 Spring Boot 应用：仅扫描本包（不干扰既有 integration 集成测试），
 * 触发 web-doc 自动装配与 SpringDoc。
 */
@SpringBootApplication(scanBasePackages = "cn.labzen.web.doc.realapi")
public class RealApiTestApplication {
}
