package com.lgt.scheduler.task.infrastructure.persistence.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.time.LocalDateTime;

/**
 * 抓取结果，task_id 唯一索引保证重复消费只落一份。
 *
 * @author lgt
 */
@Data
@TableName("crawl_result")
public class CrawlResult {

    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long taskId;

    private String title;

    private String contentText;

    private Integer httpStatus;

    private String contentType;

    private Integer durationMs;

    /** NOT NULL，执行器必须显式赋值，缺失即 DB 报错，属于有意的 fail-fast */
    private LocalDateTime fetchedAt;

    @TableField(insertStrategy = FieldStrategy.NOT_NULL)
    private LocalDateTime createdAt;
}