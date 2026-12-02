package com.lgt.scheduler.task.api;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.lgt.scheduler.common.ApiResponse;
import com.lgt.scheduler.config.CrawlThreadPoolExecutor;
import com.lgt.scheduler.config.ExecutorProperties;
import com.lgt.scheduler.config.RejectedTaskHandler;
import com.lgt.scheduler.task.api.dto.TaskSubmitRequest;
import com.lgt.scheduler.task.api.dto.TaskSubmitResponse;
import com.lgt.scheduler.task.application.TaskApplicationService;
import com.lgt.scheduler.task.infrastructure.persistence.entity.CrawlTask;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 任务接口：提交、详情、分页、取消、线程池观测。
 *
 * @author lgt
 */
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class TaskController {

    private final TaskApplicationService taskApplicationService;
    private final CrawlThreadPoolExecutor crawlExecutor;
    private final ExecutorProperties executorProperties;
    private final RejectedTaskHandler rejectedTaskHandler;

    @PostMapping("/tasks")
    public ApiResponse<TaskSubmitResponse> submit(@Valid @RequestBody TaskSubmitRequest request) {
        return ApiResponse.ok(taskApplicationService.submit(request));
    }

    @GetMapping("/tasks/{id}")
    public ApiResponse<CrawlTask> get(@PathVariable("id") Long id) {
        return ApiResponse.ok(taskApplicationService.getById(id));
    }

    @GetMapping("/tasks")
    public ApiResponse<Page<CrawlTask>> page(@RequestParam(name = "page", defaultValue = "1") int page,
                                             @RequestParam(name = "size", defaultValue = "20") int size,
                                             @RequestParam(name = "status", required = false) String status,
                                             @RequestParam(name = "domain", required = false) String domain) {
        return ApiResponse.ok(taskApplicationService.page(page, size, status, domain));
    }

    @PostMapping("/tasks/{id}/cancel")
    public ApiResponse<CrawlTask> cancel(@PathVariable("id") Long id) {
        return ApiResponse.ok(taskApplicationService.cancel(id));
    }

    @GetMapping("/executor/stats")
    public ApiResponse<Map<String, Object>> executorStats() {
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("corePoolSize", crawlExecutor.getCorePoolSize());
        stats.put("maxPoolSize", crawlExecutor.getMaximumPoolSize());
        stats.put("poolSize", crawlExecutor.getPoolSize());
        stats.put("activeCount", crawlExecutor.getActiveCount());
        stats.put("queueSize", crawlExecutor.getQueue().size());
        stats.put("queueCapacity", executorProperties.getQueueCapacity());
        stats.put("completedTaskCount", crawlExecutor.getCompletedTaskCount());
        stats.put("largestPoolSize", crawlExecutor.getLargestPoolSize());
        stats.put("rejectedCount", rejectedTaskHandler.getRejectedCount());
        return ApiResponse.ok(stats);
    }
}