package com.lgt.scheduler.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * 域名限流参数，对应 application.yml 的 app.limiter。
 * 限流是保护手段而非业务功能，参数非法必须在启动期失败，不允许带病运行。
 *
 * @author lgt
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "app.limiter")
public class LimiterProperties {

    /** 关闭后限流器恒放行，仅用于本地排查链路问题 */
    private boolean enabled = true;

    /**
     * 单域名在窗口内允许放行的请求数。
     * windowSeconds=1 时即 QPS；大于 1 时语义为「每窗口许可数」，不要按秒理解。
     */
    @Min(1)
    private int defaultPermitsPerSecond = 5;

    /** 滑动窗口长度（秒），决定 Lua 内 ZSET 的清理边界 */
    @Min(1)
    @Max(60)
    private int windowSeconds = 1;

    /** 动态调参上限，防止运行期把阈值放大到失控；这里再兜一个绝对上限 */
    @Min(1)
    @Max(1000)
    private int maxPermitsPerSecond = 50;

    @AssertTrue(message = "app.limiter.max-permits-per-second 必须大于等于 default-permits-per-second")
    public boolean isPermitsRangeValid() {
        return maxPermitsPerSecond >= defaultPermitsPerSecond;
    }
}