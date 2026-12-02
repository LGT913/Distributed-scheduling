package com.lgt.scheduler.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

/**
 * URL 去重参数，对应 application.yml 的 app.dedup。
 *
 * @author lgt
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "app.dedup")
public class DedupProperties {

    /** 是否启用 Bloom 预过滤，关闭后仅依赖数据库唯一索引 */
    private boolean bloomEnabled = true;

    /** 预期写入量，决定位图大小 */
    @Min(1000)
    private long bloomExpectedInsertions = 1_000_000L;

    /** 可接受误判率，越小位图越大 */
    @DecimalMin("0.001")
    @DecimalMax("0.1")
    private double bloomFalsePositiveRate = 0.01;
}