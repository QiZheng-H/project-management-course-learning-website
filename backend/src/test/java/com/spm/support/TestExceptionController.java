package com.spm.support;

import com.spm.common.api.ApiResponse;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 仅测试上下文加载，用于验证 404 与 500 的统一异常出口；不会出现在运行中的 Swagger。
 */
@RestController
@RequestMapping("/api/v1/test-support")
@Hidden
public class TestExceptionController {

    @GetMapping("/not-found")
    public ApiResponse<Void> businessNotFound() {
        throw new BusinessException(ErrorCode.NOT_FOUND, "测试资源不存在");
    }

    @GetMapping("/boom")
    public ApiResponse<Void> unexpectedError() {
        throw new IllegalStateException("SQL syntax error: SELECT password_hash FROM sys_user");
    }
}
