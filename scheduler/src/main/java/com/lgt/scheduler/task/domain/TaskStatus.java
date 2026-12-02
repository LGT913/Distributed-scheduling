package com.lgt.scheduler.task.domain;

/**
 * 任务状态机词汇表，所有状态迁移以数据库条件更新为准。
 *
 * @author lgt
 */
public enum TaskStatus {

    /** 已提交待消费 */
    QUEUED,

    /** 已被某个 worker 抢占执行中 */
    RUNNING,

    /** 可重试失败，等待下一次调度 */
    RETRY_WAIT,

    /** 抓取与结果落库均成功 */
    SUCCESS,

    /** 不可重试失败或重试次数耗尽 */
    FAILED,

    /** 用户在 QUEUED/RETRY_WAIT 阶段主动取消 */
    CANCELLED
}