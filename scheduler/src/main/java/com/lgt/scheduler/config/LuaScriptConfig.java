package com.lgt.scheduler.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.io.Resource;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.util.StreamUtils;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * Lua 脚本装配，脚本内容放 resources/lua，禁止在 Java 里拼接脚本字符串。
 *
 * @author lgt
 */
@Configuration
public class LuaScriptConfig {

    @Bean
    public RedisScript<List> delayPopScript(
            @Value("classpath:lua/delay_pop.lua") Resource resource) throws IOException {
        try (InputStream input = resource.getInputStream()) {
            String script = StreamUtils.copyToString(input, StandardCharsets.UTF_8);
            return new DefaultRedisScript<>(script, List.class);
        }

    }
    @Bean
    public RedisScript<List> rateLimitScript(
            @Value("classpath:lua/sliding_window.lua") Resource resource) throws IOException {
        try (InputStream input = resource.getInputStream()) {
            String script = StreamUtils.copyToString(input, StandardCharsets.UTF_8);
            return new DefaultRedisScript<>(script, List.class);
        }
    }
}