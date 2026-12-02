package com.lgt.scheduler.common;

import java.util.UUID;

/**
 * 链路追踪 ID 生成器，保证长度与格式统一。
 *
 * @author lgt
 */
public final class TraceIds {

    private static final int TRACE_ID_LENGTH = 16;
    private static final String DASH = "-";
    private static final String EMPTY = "";
    /** MDC 中链路追踪键，与日志模板 %X{traceId} 对应 */
    public static final String MDC_TRACE_ID = "traceId";

    private TraceIds() {
    }

    public static String next() {
        return UUID.randomUUID().toString().replace(DASH, EMPTY).substring(0, TRACE_ID_LENGTH);
    }
}