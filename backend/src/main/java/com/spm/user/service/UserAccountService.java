package com.spm.user.service;

import com.spm.auth.security.UserPrincipal;
import org.springframework.security.core.userdetails.UserDetailsService;

import java.util.Collection;
import java.util.List;

public interface UserAccountService extends UserDetailsService {

    @Override
    UserPrincipal loadUserByUsername(String username);

    /**
     * 自助注册入口：只创建 STUDENT 账号，角色不接受调用方传入。
     *
     * @return 新建账号的认证主体（由认证服务转为对外响应，密码哈希不得返回给前端）
     */
    UserPrincipal registerStudent(String username, String password, String displayName);

    /**
     * 供课程模块校验教学团队成员、展示成员姓名使用的只读账号查询。
     * 返回结果只含账号摘要，不包含密码哈希；不存在的 ID 会被忽略。
     */
    List<UserAccountLookup> findAccountsByIds(Collection<Long> userIds);
}
