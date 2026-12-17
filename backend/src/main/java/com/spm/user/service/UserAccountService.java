package com.spm.user.service;

import com.spm.auth.security.UserPrincipal;
import org.springframework.security.core.userdetails.UserDetailsService;

public interface UserAccountService extends UserDetailsService {

    @Override
    UserPrincipal loadUserByUsername(String username);
}
