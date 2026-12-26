package com.spm.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @Schema(description = "登录用户名：以字母开头，4-32 位字母、数字或下划线；保存时统一转小写", example = "student02",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "用户名不能为空")
        @Pattern(regexp = "^[A-Za-z][A-Za-z0-9_]{3,31}$",
                message = "用户名须以字母开头，长度为 4-32 位，仅可包含字母、数字和下划线")
        String username,

        @Schema(description = "登录密码：8-64 位可见 ASCII 字符，至少包含一个字母和一个数字，不允许空白",
                example = "Student@456", requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "密码不能为空")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d)[\\x21-\\x7E]{8,64}$",
                message = "密码须为 8-64 位可见 ASCII 字符，至少包含字母和数字，不允许空白")
        String password,

        @Schema(description = "展示名称，去除首尾空白后 1-100 个字符", example = "新同学",
                requiredMode = Schema.RequiredMode.REQUIRED)
        @NotBlank(message = "展示名称不能为空")
        @Size(max = 100, message = "展示名称长度不能超过 100 个字符")
        String displayName) {
}
