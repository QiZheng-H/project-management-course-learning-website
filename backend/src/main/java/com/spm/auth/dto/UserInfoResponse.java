package com.spm.auth.dto;

import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

public record UserInfoResponse(
        @Schema(description = "用户主键", example = "3") Long id,
        @Schema(description = "登录用户名", example = "student01") String username,
        @Schema(description = "展示名称", example = "演示学员") String displayName,
        @ArraySchema(arraySchema = @Schema(description = "角色编码列表"),
                schema = @Schema(description = "角色编码", example = "STUDENT",
                        allowableValues = {"STUDENT", "TEACHER", "ADMIN"}))
        List<String> roles) {

    public UserInfoResponse {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }
}
