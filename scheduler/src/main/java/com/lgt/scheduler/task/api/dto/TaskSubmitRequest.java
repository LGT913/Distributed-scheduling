package com.lgt.scheduler.task.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import lombok.Data;

import java.util.List;

/**
 * 批量提交请求，单次最多 50 条。
 *
 * @author lgt
 */
@Data
public class TaskSubmitRequest {

    @NotEmpty(message = "urls 不能为空")
    @Size(max = 50, message = "单次最多提交 50 条")
    private List<@NotBlank(message = "URL 不能为空") @Size(max = 2048) String> urls;
}