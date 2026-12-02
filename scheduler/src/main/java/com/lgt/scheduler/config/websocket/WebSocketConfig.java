package com.lgt.scheduler.config.websocket;

import com.lgt.scheduler.config.security.SecurityProperties;
import com.lgt.scheduler.monitor.websocket.MonitorWebSocketHandler;
import com.lgt.scheduler.monitor.websocket.WsHandshakeInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.socket.config.annotation.EnableWebSocket;
import org.springframework.web.socket.config.annotation.WebSocketConfigurer;
import org.springframework.web.socket.config.annotation.WebSocketHandlerRegistry;

/**
 * WebSocketConfig
 *
 * @author lgt
 */
@Configuration
@EnableWebSocket
@RequiredArgsConstructor
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
public class WebSocketConfig implements WebSocketConfigurer {

    public static final String MONITOR_PATH = "/ws/monitor";

    private final MonitorWebSocketHandler monitorHandler;
    private final WsHandshakeInterceptor wsHandshakeInterceptor;
    private final SecurityProperties securityProperties;

    @Override
    public void registerWebSocketHandlers(WebSocketHandlerRegistry registry) {
        registry.addHandler(monitorHandler, MONITOR_PATH)
                .addInterceptors(wsHandshakeInterceptor)
                .setAllowedOrigins(securityProperties.getAllowedOrigins().toArray(String[]::new));
    }
}