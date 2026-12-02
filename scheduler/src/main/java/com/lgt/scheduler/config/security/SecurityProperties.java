package com.lgt.scheduler.config.security;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * 管理接口与 WebSocket 握手的安全参数。
 *
 * @author lgt
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "app.security")
public class SecurityProperties {

    /** 管理令牌，长度不足 24 或为空时启动失败 */
    @NotBlank
    @Size(min = 24)
    private String adminToken;

    /** WebSocket 允许的 Origin 白名单 */
    @NotEmpty
    private List<String> allowedOrigins = List.of("http://localhost:8080");

    /** 每个管理令牌每分钟允许的请求数，<=0 表示关闭限流 */
    @Min(0)
    private int adminRateLimitPerMinute = 100;
}
