package com.spm.common.api;

import com.spm.common.exception.ErrorCode;

/**
 * 统一响应体。成功时 code=0、message=success；失败时保留非零业务码并配合对应 HTTP 状态码。
 */
public record ApiResponse<T>(int code, String message, T data) {

    public static <T> ApiResponse<T> success(T data) {
        return new ApiResponse<>(ErrorCode.SUCCESS.getCode(), ErrorCode.SUCCESS.getMessage(), data);
    }

    public static ApiResponse<Void> success() {
        return success(null);
    }

    public static <T> ApiResponse<T> failure(ErrorCode errorCode, String message) {
        String safeMessage = (message == null || message.isBlank())
                ? errorCode.getMessage()
                : message;
        return new ApiResponse<>(errorCode.getCode(), safeMessage, null);
    }
}
