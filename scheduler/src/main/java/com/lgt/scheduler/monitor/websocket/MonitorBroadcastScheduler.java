package com.lgt.scheduler.monitor.websocket;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lgt.scheduler.monitor.service.MonitorSnapshotService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * MonitorBroadcastScheduler
 *
 * @author lgt
 */
@Slf4j
@Component
@Profile("!test")
@RequiredArgsConstructor
public class MonitorBroadcastScheduler {

    private static final long PUSH_INTERVAL_MS = 2000L;

    private final MonitorSnapshotService monitorSnapshotService;
    private final MonitorWebSocketHandler monitorWebSocketHandler;
    private final ObjectMapper objectMapper;

    @Scheduled(fixedDelay = PUSH_INTERVAL_MS)
    public void pushSnapshot() {
        if (monitorWebSocketHandler.connectionCount() == 0) {
            return;
        }
        try {
            String payload = objectMapper.writeValueAsString(monitorSnapshotService.snapshot());
            monitorWebSocketHandler.broadcast(payload);
        } catch (JsonProcessingException e) {
            log.warn("监控快照序列化失败", e);
        }
    }
}