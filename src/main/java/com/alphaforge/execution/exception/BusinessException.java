package com.alphaforge.execution.exception;

import lombok.Getter;

/**
 * 业务异常：用于承载可预期的业务规则校验失败场景（如状态机非法流转、密钥未配置等），
 * 由 {@link com.alphaforge.execution.exception.GlobalExceptionHandler} 统一捕获并转换为标准响应体。
 */
@Getter
public class BusinessException extends RuntimeException {

    /** 业务错误码 */
    private final int code;

    public BusinessException(String message) {
        super(message);
        this.code = -1;
    }

    public BusinessException(int code, String message) {
        super(message);
        this.code = code;
    }
}
