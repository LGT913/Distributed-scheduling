package com.lgt.scheduler.config;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotEmpty;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.validation.annotation.Validated;

import java.util.List;

/**
 * 抓取与 SSRF 防护参数。
 *
 * @author lgt
 */
@Data
@Component
@Validated
@ConfigurationProperties(prefix = "app.crawler")
public class CrawlProperties {

    @Min(500)
    private int connectTimeout = 3000;

    @Min(500)
    private int readTimeout = 5000;

    @Min(1024)
    private int maxBodyBytes = 1048576;

    @Min(0)
    @Max(10)
    private int maxRedirects = 3;

    @Min(1000)
    private int maxTextLength = 20000;

    private String userAgent = "CrawlerScheduler/1.0";

    @NotEmpty
    private List<String> allowedSchemes = List.of("http", "https");

    @NotEmpty
    private List<Integer> allowedPorts = List.of(80, 443);

    private boolean allowPrivateAddress = false;
}
