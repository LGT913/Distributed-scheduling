package com.lgt.scheduler.task.api;

import com.lgt.scheduler.common.ApiResponse;
import com.lgt.scheduler.config.CrawlThreadPoolExecutor;
import com.lgt.scheduler.task.api.dto.ThreadPoolAdjustRequest;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ExecutorAdminController
 *
 * @author lgt
 */
@RestController
@RequestMapping("/api/admin/executor")
@RequiredArgsConstructor
public class ExecutorAdminController {

    private final CrawlThreadPoolExecutor crawlExecutor;

    @PostMapping("/thread-pool")
    public ApiResponse<Map<String, Object>> adjust(@Valid @RequestBody ThreadPoolAdjustRequest request) {
        crawlExecutor.adjustPoolSize(request.getCorePoolSize(), request.getMaxPoolSize());
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("corePoolSize", crawlExecutor.getCorePoolSize());
        stats.put("maxPoolSize", crawlExecutor.getMaximumPoolSize());
        stats.put("poolSize", crawlExecutor.getPoolSize());
        stats.put("activeCount", crawlExecutor.getActiveCount());
        return ApiResponse.ok(stats);
    }
}