package com.spm.user.service;

import com.spm.auth.security.UserPrincipal;
import org.springframework.security.core.userdetails.UserDetailsService;

public interface UserAccountService extends UserDetailsService {

    @Override
    UserPrincipal loadUserByUsername(String username);

    /**
     * 自助注册入口：只创建 STUDENT 账号，角色不接受调用方传入。
     *
     * @return 新建账号的认证主体（由认证服务转为对外响应，密码哈希不得返回给前端）
     */
    UserPrincipal registerStudent(String username, String password, String displayName);
}
