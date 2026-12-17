package com.spm.user.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.spm.auth.security.UserPrincipal;
import com.spm.user.entity.SysUser;
import com.spm.user.mapper.SysRoleMapper;
import com.spm.user.mapper.SysUserMapper;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
public class UserAccountServiceImpl implements UserAccountService {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;

    public UserAccountServiceImpl(SysUserMapper userMapper, SysRoleMapper roleMapper) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
    }

    @Override
    @Transactional(readOnly = true)
    public UserPrincipal loadUserByUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new UsernameNotFoundException("用户名或密码错误");
        }
        String normalizedUsername = username.trim();
        SysUser user = userMapper.selectOne(
                Wrappers.<SysUser>lambdaQuery().eq(SysUser::getUsername, normalizedUsername));
        if (user == null) {
            throw new UsernameNotFoundException("用户名或密码错误");
        }
        List<String> roles = roleMapper.selectRoleCodesByUserId(user.getId());
        return new UserPrincipal(
                user.getId(),
                user.getUsername(),
                user.getPasswordHash(),
                user.getDisplayName(),
                Boolean.TRUE.equals(user.getEnabled()),
                roles);
    }
}
