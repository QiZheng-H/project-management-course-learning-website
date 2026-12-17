package com.spm.common.exception;

import org.springframework.http.HttpStatus;

public enum ErrorCode {
    SUCCESS(0, "success", HttpStatus.OK),
    VALIDATION_ERROR(40001, "请求参数校验失败", HttpStatus.BAD_REQUEST),
    BAD_REQUEST(40002, "请求参数格式错误", HttpStatus.BAD_REQUEST),
    AUTHENTICATION_REQUIRED(40101, "未登录、登录已过期或令牌无效", HttpStatus.UNAUTHORIZED),
    INVALID_CREDENTIALS(40102, "用户名或密码错误", HttpStatus.UNAUTHORIZED),
    FORBIDDEN(40301, "无权访问该资源", HttpStatus.FORBIDDEN),
    NOT_FOUND(40401, "请求的资源不存在", HttpStatus.NOT_FOUND),
    METHOD_NOT_ALLOWED(40501, "不支持该请求方法", HttpStatus.METHOD_NOT_ALLOWED),
    CONFLICT(40901, "当前资源状态不允许该操作", HttpStatus.CONFLICT),
    UNSUPPORTED_MEDIA_TYPE(41501, "不支持该内容类型", HttpStatus.UNSUPPORTED_MEDIA_TYPE),
    BUSINESS_RULE_VIOLATION(42201, "业务规则校验失败", HttpStatus.UNPROCESSABLE_ENTITY),
    INTERNAL_ERROR(50001, "系统繁忙，请稍后重试", HttpStatus.INTERNAL_SERVER_ERROR);

    private final int code;
    private final String message;
    private final HttpStatus status;

    ErrorCode(int code, String message, HttpStatus status) {
        this.code = code;
        this.message = message;
        this.status = status;
    }

    public int getCode() {
        return code;
    }

    public String getMessage() {
        return message;
    }

    public HttpStatus getStatus() {
        return status;
    }
}
