package com.lgt.scheduler.task.infrastructure.persistence.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.lgt.scheduler.task.infrastructure.persistence.entity.CrawlResult;
import org.apache.ibatis.annotations.Mapper;

/**
 * 结果表 Mapper，仅插入与按 task_id 查询。
 *
 * @author lgt
 */
@Mapper
public interface CrawlResultMapper extends BaseMapper<CrawlResult> {
}