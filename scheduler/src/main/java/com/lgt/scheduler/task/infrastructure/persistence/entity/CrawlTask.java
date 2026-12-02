package com.lgt.scheduler.task.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import com.baomidou.mybatisplus.annotation.Version;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.fasterxml.jackson.databind.ser.std.ToStringSerializer;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 爬虫任务，状态机的事实源；所有状态迁移以条件更新为准。
 *
 * @author lgt
 */
@Data
@TableName("crawl_task")
public class CrawlTask {

    /** 雪花 ID，JSON 序列化为字符串，避免前端 Number 精度丢失 */
    @TableId(type = IdType.ASSIGN_ID)
    @JsonSerialize(using = ToStringSerializer.class)
    private Long id;

    private String canonicalUrl;

    private String urlHash;

    /** 规范化域名，Day3 按域名限流的维度 */
    private String domain;

    /** QUEUED/RUNNING/RETRY_WAIT/SUCCESS/FAILED/CANCELLED，与 TaskStatus 对应 */
    private String status;

    private Integer attemptCount;

    private Integer maxAttempts;

    /** RETRY_WAIT 状态下有值，Day2 延迟扫描的依据 */
    private LocalDateTime nextRunAt;

    private String workerId;

    /** 租约到期时间，RUNNING 时有值 */
    private LocalDateTime leaseUntil;

    private String lastError;

    @Version
    private Integer version;

    /** 交给数据库 DEFAULT CURRENT_TIMESTAMP(3)，为空时不参与 INSERT */
    @TableField(insertStrategy = FieldStrategy.NOT_NULL)
    private LocalDateTime createdAt;

    /** 只由数据库 ON UPDATE 维护，应用任何更新都不写该字段 */
    @TableField(insertStrategy = FieldStrategy.NOT_NULL, updateStrategy = FieldStrategy.NEVER)
    private LocalDateTime updatedAt;
}