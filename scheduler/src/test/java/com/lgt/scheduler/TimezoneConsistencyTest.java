package com.lgt.scheduler;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 端到端时区一致性验证：JVM -> JDBC -> MySQL。
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles({"local", "test"})
class TimezoneConsistencyTest {

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void databaseNowShouldMatchJvmNow() {
        LocalDateTime dbNow = jdbcTemplate.queryForObject("SELECT NOW(3)", LocalDateTime.class);
        LocalDateTime jvmNow = LocalDateTime.now();
        long diffMillis = Math.abs(Duration.between(dbNow, jvmNow).toMillis());
        assertThat(dbNow).isNotNull();
        assertThat(diffMillis)
                .as("数据库时间[%s]与JVM时间[%s]偏差过大，检查serverTimezone与user.timezone", dbNow, jvmNow)
                .isLessThan(2000L);
    }

    @Test
    void defaultTimestampColumnShouldUseShanghaiTimezone() {
        long id = 900000000000000001L;
        String hash = "a".repeat(64);
        LocalDateTime jvmNow = LocalDateTime.now();

        jdbcTemplate.update("""
                INSERT INTO crawl_task(id, canonical_url, url_hash, domain, status)
                VALUES (?, ?, ?, ?, ?)
                """, id, "https://example.com/tz-probe", hash, "example.com", "QUEUED");
        try {
            LocalDateTime createdAt = jdbcTemplate.queryForObject(
                    "SELECT created_at FROM crawl_task WHERE id = ?", LocalDateTime.class, id);
            assertThat(createdAt).isNotNull();
            long diffMillis = Math.abs(Duration.between(createdAt, jvmNow).toMillis());
            assertThat(diffMillis)
                    .as("created_at[%s]与JVM时间[%s]偏差过大，DEFAULT CURRENT_TIMESTAMP 时区不对", createdAt, jvmNow)
                    .isLessThan(2000L);
        } finally {
            jdbcTemplate.update("DELETE FROM crawl_task WHERE id = ?", id);
        }
    }
}
