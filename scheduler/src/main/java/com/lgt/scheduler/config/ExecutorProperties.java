package com.lgt.scheduler.config;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * 抓取线程池参数绑定，所有参数集中配置并做范围校验。
 *
 * @author lgt
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "app.executor")
public class ExecutorProperties {

    @Min(1)
    @Max(512)
    private int corePoolSize = 16;

    @Min(1)
    @Max(1024)
    private int maxPoolSize = 32;

    @Min(1)
    @Max(100000)
    private int queueCapacity = 200;

    @Min(0)
    private long keepAliveSeconds = 60;

    private String threadNamePrefix = "crawl-worker-";

    @Min(1)
    private long awaitTerminationSeconds = 30;

    private boolean rejectedTaskLogEnabled = true;

    @AssertTrue(message = "app.executor.max-pool-size 必须大于等于 core-pool-size")
    public boolean isPoolSizeValid() {
        return maxPoolSize >= corePoolSize;
    }
}
