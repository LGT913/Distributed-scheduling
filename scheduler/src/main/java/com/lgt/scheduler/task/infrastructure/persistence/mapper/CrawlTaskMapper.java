package com.lgt.scheduler.task.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lgt.scheduler.task.infrastructure.persistence.entity.CrawlTask;
import org.apache.ibatis.annotations.Mapper;

/**
 * 任务表 Mapper，单表 CRUD 与条件更新全部走 Wrapper。
 *
 * @author lgt
 */
@Mapper
public interface CrawlTaskMapper extends BaseMapper<CrawlTask> {
}