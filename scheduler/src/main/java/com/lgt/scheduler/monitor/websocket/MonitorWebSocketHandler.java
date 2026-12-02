package com.lgt.scheduler.monitor.websocket;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.TextWebSocketHandler;

import java.io.IOException;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/**
 * MonitorWebSocketHandler
 *
 * @author lgt
 */
@Slf4j
@Component
public class MonitorWebSocketHandler extends TextWebSocketHandler {

    private static final int MAX_SESSIONS = 50;

    private final Set<WebSocketSession> sessions = ConcurrentHashMap.newKeySet();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) throws Exception {
        if (sessions.size() >= MAX_SESSIONS) {
            session.close(CloseStatus.SERVICE_OVERLOAD);
            return;
        }
        sessions.add(session);
        log.info("监控连接建立 id={}, 当前={}", session.getId(), sessions.size());
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        sessions.remove(session);
    }

    public void broadcast(String payload) {
        TextMessage message = new TextMessage(payload);
        for (WebSocketSession session : sessions) {
            sendQuietly(session, message);
        }
    }

    public int connectionCount() {
        return sessions.size();
    }

    private void sendQuietly(WebSocketSession session, TextMessage message) {
        try {
            session.sendMessage(message);
        } catch (IOException e) {
            sessions.remove(session);
            log.debug("推送失败并移除连接 id={}", session.getId(), e);
        }
    }
}