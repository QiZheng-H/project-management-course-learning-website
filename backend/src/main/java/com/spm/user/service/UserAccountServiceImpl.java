package com.spm.user.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.spm.auth.security.UserPrincipal;
import com.spm.common.exception.BusinessException;
import com.spm.common.exception.ErrorCode;
import com.spm.user.entity.SysRole;
import com.spm.user.entity.SysUser;
import com.spm.user.mapper.SysRoleMapper;
import com.spm.user.mapper.SysUserMapper;
import com.spm.user.mapper.SysUserRoleMapper;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

@Service
public class UserAccountServiceImpl implements UserAccountService {

    private final SysUserMapper userMapper;
    private final SysRoleMapper roleMapper;
    private final SysUserRoleMapper userRoleMapper;
    private final PasswordEncoder passwordEncoder;

    public UserAccountServiceImpl(SysUserMapper userMapper, SysRoleMapper roleMapper,
                                  SysUserRoleMapper userRoleMapper, PasswordEncoder passwordEncoder) {
        this.userMapper = userMapper;
        this.roleMapper = roleMapper;
        this.userRoleMapper = userRoleMapper;
        this.passwordEncoder = passwordEncoder;
    }

    @Override
    @Transactional(readOnly = true)
    public UserPrincipal loadUserByUsername(String username) {
        if (username == null || username.isBlank()) {
            throw new UsernameNotFoundException("用户名或密码错误");
        }
        String normalizedUsername = normalizeUsername(username);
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

    @Override
    @Transactional
    public UserPrincipal registerStudent(String username, String password, String displayName) {
        String normalizedUsername = normalizeUsername(username);
        String normalizedDisplayName = displayName == null ? "" : displayName.trim();
        if (normalizedDisplayName.isEmpty() || normalizedDisplayName.length() > 100) {
            throw new BusinessException(ErrorCode.VALIDATION_ERROR, "展示名称去除首尾空白后须为 1-100 个字符");
        }
        if (usernameExists(normalizedUsername)) {
            throw new BusinessException(ErrorCode.CONFLICT, "用户名已存在");
        }
        SysRole studentRole = roleMapper.selectOne(
                Wrappers.<SysRole>lambdaQuery().eq(SysRole::getRoleCode, "STUDENT"));
        if (studentRole == null) {
            throw new IllegalStateException("角色字典缺少 STUDENT");
        }

        SysUser user = new SysUser();
        user.setUsername(normalizedUsername);
        user.setPasswordHash(passwordEncoder.encode(password));
        user.setDisplayName(normalizedDisplayName);
        user.setEnabled(true);
        try {
            userMapper.insert(user);
            user.setCreatedBy(user.getId());
            user.setUpdatedBy(user.getId());
            userMapper.updateById(user);
            userRoleMapper.insertAssignment(user.getId(), studentRole.getId(), user.getId());
        } catch (DataIntegrityViolationException exception) {
            // 并发注册由唯一约束兜底；不把底层 SQL 错误暴露给调用方。
            throw new BusinessException(ErrorCode.CONFLICT, "用户名已存在");
        }
        return new UserPrincipal(user.getId(), user.getUsername(), user.getPasswordHash(),
                user.getDisplayName(), true, List.of("STUDENT"));
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserAccountLookup> findAccountsByIds(Collection<Long> userIds) {
        if (userIds == null || userIds.isEmpty()) {
            return List.of();
        }
        List<Long> ids = userIds.stream()
                .filter(Objects::nonNull)
                .filter(id -> id > 0)
                .distinct()
                .toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        return userMapper.selectBatchIds(ids).stream()
                .sorted(Comparator.comparing(SysUser::getId))
                .map(user -> new UserAccountLookup(
                        user.getId(),
                        user.getUsername(),
                        user.getDisplayName(),
                        Boolean.TRUE.equals(user.getEnabled()),
                        roleMapper.selectRoleCodesByUserId(user.getId())))
                .toList();
    }

    private boolean usernameExists(String username) {
        return userMapper.selectCount(
                Wrappers.<SysUser>lambdaQuery().eq(SysUser::getUsername, username)) > 0;
    }

    private String normalizeUsername(String username) {
        return username == null ? "" : username.trim().toLowerCase(java.util.Locale.ROOT);
    }
}
