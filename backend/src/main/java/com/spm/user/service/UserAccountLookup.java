package com.spm.user.service;

import java.util.List;

/**
 * 用户模块向其他业务模块提供的只读账号摘要。
 * 不包含密码哈希，避免跨模块调用方接触认证凭据。
 */
public record UserAccountLookup(
        Long id,
        String username,
        String displayName,
        boolean enabled,
        List<String> roles) {

    public UserAccountLookup {
        roles = roles == null ? List.of() : List.copyOf(roles);
    }
}
