package com.alphaforge.execution.exception;

import com.alphaforge.execution.dto.ApiResponse;
import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * 全局异常处理器：统一拦截 Controller 层抛出的异常，转换为标准 {@link ApiResponse} 响应体，
 * 避免异常堆栈直接暴露给调用方（Python 策略端 / 前端看板）。
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /**
     * 业务异常：预期内的规则校验失败，直接返回业务错误信息。
     */
    @ExceptionHandler(BusinessException.class)
    public ApiResponse<Void> handleBusinessException(BusinessException e) {
        log.warn("业务异常：{}", e.getMessage());
        return ApiResponse.fail(e.getCode(), e.getMessage());
    }

    /**
     * 请求体参数校验失败（@Valid 触发）。
     */
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ApiResponse<Void> handleValidException(MethodArgumentNotValidException e) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .findFirst()
                .map(error -> error.getField() + "：" + error.getDefaultMessage())
                .orElse("请求参数校验失败");
        log.warn("参数校验失败：{}", message);
        return ApiResponse.fail(message);
    }

    /**
     * 请求参数约束校验失败（@Validated 触发）。
     */
    @ExceptionHandler(ConstraintViolationException.class)
    public ApiResponse<Void> handleConstraintViolation(ConstraintViolationException e) {
        log.warn("请求参数约束校验失败：{}", e.getMessage());
        return ApiResponse.fail(e.getMessage());
    }

    /**
     * 兜底异常处理：未被预期到的系统级异常，避免服务对外暴露内部实现细节。
     */
    @ExceptionHandler(Exception.class)
    public ApiResponse<Void> handleUnexpectedException(Exception e) {
        log.error("系统异常", e);
        return ApiResponse.fail("系统内部异常，请联系管理员");
    }
}
