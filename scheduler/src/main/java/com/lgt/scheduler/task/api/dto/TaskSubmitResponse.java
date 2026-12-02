package com.lgt.scheduler.task.api.dto;

import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.AllArgsConstructor;
import lombok.Data;

import java.util.List;

/**
 * 批量提交结果，逐条给出 accepted / skipped / failed。
 *
 * @author lgt
 */
@Data
@AllArgsConstructor
public class TaskSubmitResponse {

    private List<Item> items;

    /**
     * 单条提交结果。
     *
     * @author lgt
     */
    @Data
    @AllArgsConstructor
    public static class Item {

        @JsonSerialize(using = ToStringSerializer.class)
        private Long taskId;

        private String url;

        private boolean accepted;

        private String reason;

        public static Item accepted(Long taskId, String url) {
            return new Item(taskId, url, true, "已入队");
        }

        public static Item skipped(Long taskId, String url) {
            return new Item(taskId, url, false, "URL 已存在，复用原任务");
        }

        public static Item failed(String url, String reason) {
            return new Item(null, url, false, reason);
        }
    }
}