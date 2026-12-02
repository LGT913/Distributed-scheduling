package com.lgt.scheduler.config.security;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.lgt.scheduler.common.ApiResponse;
import com.lgt.scheduler.common.ErrorCode;
import com.lgt.scheduler.limiter.domain.RateLimitDecision;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * 管理接口限流过滤器。只在 SecurityConfig 中实例化，
 * 不加 @Component，避免 Boot 重复注册到 Servlet 容器。
 *
 * @author lgt
 */
@RequiredArgsConstructor
public class AdminRateLimitFilter extends OncePerRequestFilter {

    private static final String API_PREFIX = "/api/";
    private static final String ROLE_ADMIN = "ROLE_ADMIN";
    private static final long MILLIS_PER_SECOND = 1000L;
    private static final String HEADER_RETRY_AFTER = "Retry-After";

    private final AdminRateLimitGuard adminRateLimitGuard;
    private final ObjectMapper objectMapper;

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response,
                                    FilterChain filterChain) throws ServletException, IOException {
        if (!needsLimit(request)) {
            filterChain.doFilter(request, response);
            return;
        }
        RateLimitDecision decision = adminRateLimitGuard.tryAcquire(
                request.getHeader(AdminTokenFilter.HEADER_NAME));
        if (decision.isAllowed()) {
            filterChain.doFilter(request, response);
            return;
        }
        writeTooManyRequests(response, decision.getRetryAfterMillis());
    }

    /**
     * 只对已认证的管理请求限流；未认证请求交给授权过滤器返回 401，不消耗配额。
     */
    private boolean needsLimit(HttpServletRequest request) {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        return request.getRequestURI().startsWith(API_PREFIX)
                && authentication != null
                && authentication.getAuthorities().stream()
                        .anyMatch(authority -> ROLE_ADMIN.equals(authority.getAuthority()));
    }

    private void writeTooManyRequests(HttpServletResponse response, long retryAfterMillis) throws IOException {
        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.setHeader(HEADER_RETRY_AFTER,
                String.valueOf(Math.max(retryAfterMillis / MILLIS_PER_SECOND, 1)));
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        objectMapper.writeValue(response.getWriter(),
                ApiResponse.fail(ErrorCode.RATE_LIMITED.getCode(), ErrorCode.RATE_LIMITED.getMessage()));
    }
}
