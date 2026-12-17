package com.spm.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

public record LoginResponse(
        @Schema(description = "JWT 访问令牌；后续请求放在 Authorization: Bearer <token>",
                example = "eyJhbGciOiJIUzI1NiJ9...") String token,
        @Schema(description = "令牌类型，固定为 Bearer", example = "Bearer") String tokenType,
        @Schema(description = "令牌剩余有效秒数", example = "7200") long expiresIn,
        @Schema(description = "当前登录用户及角色") UserInfoResponse user) {
}
