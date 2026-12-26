package com.spm.auth.controller;

import com.spm.auth.dto.AccessCheckResponse;
import com.spm.auth.dto.LoginRequest;
import com.spm.auth.dto.LoginResponse;
import com.spm.auth.dto.RegisterRequest;
import com.spm.auth.dto.UserInfoResponse;
import com.spm.auth.security.UserPrincipal;
import com.spm.auth.service.AuthService;
import com.spm.common.api.ApiResponse;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "认证与账户（已实现）",
        description = "自助注册（固定 STUDENT）、登录、当前用户，以及管理员权限探针。")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/login")
    @SecurityRequirements
    @Operation(summary = "账号登录", description = "校验用户名与 BCrypt 密码哈希，返回 JWT 与包含角色的用户信息。失败统一返回 401，不提示账号是否存在。")
    public ApiResponse<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return ApiResponse.success(authService.login(request));
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    @SecurityRequirements
    @Operation(summary = "学员自助注册",
            description = "公开接口。仅创建 STUDENT 账号，忽略请求中的任何 role 字段；成功返回 201 与不含敏感字段的用户信息，不自动登录。用户名重复返回 409/40901。")
    public ApiResponse<UserInfoResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ApiResponse.success(authService.register(request));
    }

    @GetMapping("/me")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "查询当前登录用户", description = "必须携带有效 Bearer JWT；返回数据库中的用户名、展示名与角色。未登录或令牌无效返回 401。")
    public ApiResponse<UserInfoResponse> currentUser(@AuthenticationPrincipal UserPrincipal principal) {
        return ApiResponse.success(authService.currentUser(principal));
    }

    @GetMapping("/admin/access-check")
    @PreAuthorize("hasRole('ADMIN')")
    @SecurityRequirement(name = "bearerAuth")
    @Operation(summary = "管理员方法级权限探针（D3）",
            description = "仅 ADMIN 可访问，用于验证 @PreAuthorize 方法级权限：已登录但角色不匹配返回 403。不是 M1 业务接口。")
    public ApiResponse<AccessCheckResponse> adminAccessCheck(@AuthenticationPrincipal UserPrincipal principal) {
        UserInfoResponse currentUser = authService.currentUser(principal);
        return ApiResponse.success(new AccessCheckResponse(
                true, currentUser.id(), currentUser.username(), currentUser.roles()));
    }
}
