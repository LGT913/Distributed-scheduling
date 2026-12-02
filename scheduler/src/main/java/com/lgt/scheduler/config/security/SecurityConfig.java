package com.lgt.scheduler.config.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lgt.scheduler.common.ApiResponse;
import com.lgt.scheduler.common.ErrorCode;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.AuthorizationFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 管理 API 安全基线：无状态令牌认证、Actuator 保护、统一 401/403 JSON。
 *
 * @author lgt
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final SecurityProperties securityProperties;
    private final ObjectMapper objectMapper;
    private final AdminRateLimitGuard adminRateLimitGuard;

    /**
     * 管理接口安全链。健康检查公开，其余 API 与 Actuator 需要 ROLE_ADMIN。
     */
    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        AdminTokenFilter adminTokenFilter = new AdminTokenFilter(securityProperties);
        AdminRateLimitFilter rateLimitFilter = new AdminRateLimitFilter(adminRateLimitGuard, objectMapper);

        http
            .csrf(AbstractHttpConfigurer::disable)
            .httpBasic(AbstractHttpConfigurer::disable)
            .formLogin(AbstractHttpConfigurer::disable)
            .logout(AbstractHttpConfigurer::disable)
            .requestCache(cache -> cache.disable())
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                .dispatcherTypeMatchers(DispatcherType.ERROR).permitAll()
                .requestMatchers("/", "/index.html", "/assets/**", "/vendor/**", "/favicon.ico").permitAll()
                .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                .requestMatchers("/ws/**").permitAll()
                .requestMatchers("/api/**", "/actuator/**").hasRole("ADMIN")
                .anyRequest().denyAll())
            .exceptionHandling(handler -> handler
                .authenticationEntryPoint((request, response, ex) ->
                        writeError(response, HttpStatus.UNAUTHORIZED, ErrorCode.UNAUTHORIZED))
                .accessDeniedHandler((request, response, ex) ->
                        writeError(response, HttpStatus.FORBIDDEN, ErrorCode.FORBIDDEN)))
            .addFilterBefore(adminTokenFilter, AuthorizationFilter.class)
            .addFilterAfter(rateLimitFilter, AdminTokenFilter.class);

        return http.build();
    }

    /**
     * 禁用 Boot 默认内存用户，避免启动日志打印随机密码。
     */
    @Bean
    public UserDetailsService disabledUserDetailsService() {
        return username -> {
            throw new UsernameNotFoundException("密码登录已禁用");
        };
    }

    private void writeError(HttpServletResponse response, HttpStatus status, ErrorCode errorCode)
            throws IOException {
        response.setStatus(status.value());
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(),
                ApiResponse.fail(errorCode.getCode(), errorCode.getMessage()));
    }
}
