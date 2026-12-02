package com.lgt.scheduler.task.api.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.Data;

/**
 * ThreadPoolAdjustRequest
 *
 * @author lgt
 */
@Data
public class ThreadPoolAdjustRequest {

    @NotNull
    @Min(1)
    @Max(512)
    private Integer corePoolSize;

    @NotNull
    @Min(1)
    @Max(1024)
    private Integer maxPoolSize;

    @AssertTrue(message = "maxPoolSize 必须大于等于 corePoolSize")
    public boolean isSizeValid() {
        return corePoolSize == null || maxPoolSize == null || maxPoolSize >= corePoolSize;
    }
}