package com.lgt.scheduler.monitor.api;

import com.lgt.scheduler.common.ApiResponse;
import com.lgt.scheduler.monitor.service.MonitorSnapshotService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * MonitorController
 *
 * @author lgt
 */
@RestController
@RequestMapping("/api/monitor")
@RequiredArgsConstructor
public class MonitorController {

    private final MonitorSnapshotService monitorSnapshotService;

    @GetMapping("/snapshot")
    public ApiResponse<Map<String, Object>> snapshot() {
        return ApiResponse.ok(monitorSnapshotService.snapshot());
    }
}