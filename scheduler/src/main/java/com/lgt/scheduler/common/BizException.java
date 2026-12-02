package com.lgt.scheduler.common;

import lombok.Getter;

/**
 * 业务异常，仅用于可预期、需返回明确错误码的场景。
 *
 * @author lgt
 */
@Getter
public class BizException extends RuntimeException {

    private static final long serialVersionUID = 1L;

    private final int code;

    public BizException(ErrorCode errorCode) {
        super(errorCode.getMessage());
        this.code = errorCode.getCode();
    }

    public BizException(ErrorCode errorCode, String detail) {
        super(detail);
        this.code = errorCode.getCode();
    }
}