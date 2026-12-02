package com.lgt.scheduler.task.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lgt.scheduler.task.infrastructure.persistence.entity.OutboxEvent;
import org.apache.ibatis.annotations.Mapper;

/**
 * Outbox 事件 Mapper，单表读写走 Wrapper。
 *
 * @author lgt
 */
@Mapper
public interface OutboxEventMapper extends BaseMapper<OutboxEvent> {
}