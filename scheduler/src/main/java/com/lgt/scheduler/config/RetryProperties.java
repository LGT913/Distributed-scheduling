package com.lgt.scheduler.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * 重试与退避参数，对应 application.yml 的 app.retry。
 *
 * @author lgt
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "app.retry")
public class RetryProperties {

    /** 最大尝试次数，含首次执行 */
    @Min(1)
    @Max(10)
    private int maxAttempts = 3;

    /** 指数退避基数，单位秒 */
    @Min(1)
    private long baseBackoffSeconds = 5;

    /** 退避上限，单位秒 */
    @Min(1)
    private long maxBackoffSeconds = 300;

    /** 抖动比例，实际延迟在退避值上下浮动 */
    @DecimalMin("0.0")
    @DecimalMax("1.0")
    private double jitterRatio = 0.2;
}