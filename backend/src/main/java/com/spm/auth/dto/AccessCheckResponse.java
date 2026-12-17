package com.spm.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

/**
 * D3 方法级权限探针的响应；不是 M1 业务接口，只返回当前已认证管理员的真实身份。
 */
public record AccessCheckResponse(
        @Schema(description = "已通过 ADMIN 方法级授权", example = "true") boolean authorized,
        @Schema(description = "当前管理员主键", example = "1") Long userId,
        @Schema(description = "当前管理员用户名", example = "admin01") String username,
        @Schema(description = "当前管理员角色", example = "[\"ADMIN\"]") List<String> roles) {
}
