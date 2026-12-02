package com.lgt.scheduler.task.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * Outbox 事件，与任务状态同事务写入，由 Relay 异步发布到 MQ。
 *
 * @author lgt
 */
@Data
@TableName("outbox_event")
public class OutboxEvent {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    /** 聚合根 ID，对应 task_id */
    private Long aggregateId;

    /** 事件类型，当前只有 CRAWL_RESULT_READY */
    private String eventType;

    /** JSON 载荷，序列化在应用层完成，数据库侧只做 JSON 合法性校验 */
    private String payload;

    /** 取值见 OutboxStatus */
    private String status;

    private Integer retryCount;

    private LocalDateTime nextRetryAt;

    @TableField(insertStrategy = FieldStrategy.NOT_NULL)
    private LocalDateTime createdAt;

    @TableField(insertStrategy = FieldStrategy.NOT_NULL, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updatedAt;
}