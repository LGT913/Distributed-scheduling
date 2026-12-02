package com.lgt.scheduler.common;

import lombok.Getter;

/**
 * 业务错误码，HTTP 状态码与业务码分离。
 *
 * @author lgt
 */
@Getter
public enum ErrorCode {

    /** 提交参数缺失或 URL 语法、协议不合法 */
    INVALID_URL(40001, "URL 不合法"),

    /** 同一 url_hash 已存在任务时返回 */
    DUPLICATE_TASK(40002, "任务已存在"),

    /** 分页状态、线程池参数等请求参数不合法 */
    INVALID_PARAM(40003, "参数不合法"),

    /** 未携带或携带错误的管理令牌 */
    UNAUTHORIZED(40101, "未授权"),

    /** 已认证但无访问权限 */
    FORBIDDEN(40301, "无权访问"),

    /** 请求路径不存在 */
    NOT_FOUND(40400, "资源不存在"),

    /** 按 taskId 查询或取消时任务不存在 */
    TASK_NOT_FOUND(40401, "任务不存在"),

    /** 任务不在 QUEUED 或 RETRY_WAIT 状态时发起取消 */
    TASK_NOT_CANCELLABLE(40901, "任务当前状态不可取消"),

    /** 抓取线程池队列已满，拒绝新任务 */
    EXECUTOR_SATURATED(42901, "线程池已饱和"),

    /** 管理接口请求过于频繁 */
    RATE_LIMITED(42902, "请求过于频繁"),

    /** 未预期异常的统一兜底码 */
    INTERNAL_ERROR(50000, "系统内部错误");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}