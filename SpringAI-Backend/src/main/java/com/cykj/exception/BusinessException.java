package com.cykj.exception;

import lombok.Getter;

/**
 * 业务异常：携带 HTTP 状态码与提示信息
 */
@Getter
public class BusinessException extends RuntimeException {
    private final int code;

    public BusinessException(int code, String msg) {
        super(msg);
        this.code = code;
    }
}
