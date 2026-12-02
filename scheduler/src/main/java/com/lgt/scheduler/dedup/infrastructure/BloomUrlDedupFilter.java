package com.lgt.scheduler.dedup.infrastructure;

import com.lgt.scheduler.common.RedisKeys;
import com.lgt.scheduler.config.DedupProperties;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.redisson.api.RBloomFilter;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;

/**
 * URL 哈希布隆过滤器，仅做数据库查询前的预过滤，数据库唯一索引仍是最终判定。
 *
 * @author lgt
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class BloomUrlDedupFilter {

    private final RedissonClient redissonClient;
    private final DedupProperties dedupProperties;
    private RBloomFilter<String> bloomFilter;

    @PostConstruct
    void init() {
        if (!dedupProperties.isBloomEnabled()) {
            log.warn("URL 布隆过滤器已关闭，去重仅依赖数据库唯一索引");
            return;
        }
        RBloomFilter<String> filter = redissonClient.getBloomFilter(RedisKeys.URL_BLOOM);
        boolean initialized;
        try {
            initialized = filter.tryInit(dedupProperties.getBloomExpectedInsertions(),
                    dedupProperties.getBloomFalsePositiveRate());
        } catch (RuntimeException e) {
            throw new IllegalStateException("布隆过滤器不可用，请确认 Redis 8 已启用 BF 模块", e);
        }
        if (!initialized && !filter.isExists()) {
            throw new IllegalStateException("布隆过滤器初始化失败: " + RedisKeys.URL_BLOOM);
        }
        this.bloomFilter = filter;
        log.info("URL 布隆过滤器就绪: expectedInsertions={}, fpp={}",
                dedupProperties.getBloomExpectedInsertions(),
                dedupProperties.getBloomFalsePositiveRate());
    }

    public boolean mightContain(String urlHash) {
        return bloomFilter != null && bloomFilter.contains(urlHash);
    }

    public void add(String urlHash) {
        if (bloomFilter != null) {
            bloomFilter.add(urlHash);
        }
    }
    public boolean isEnabled() {
        return bloomFilter != null;
    }
}