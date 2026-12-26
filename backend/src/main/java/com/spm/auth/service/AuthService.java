package com.spm.auth.service;

import com.spm.auth.dto.LoginRequest;
import com.spm.auth.dto.LoginResponse;
import com.spm.auth.dto.RegisterRequest;
import com.spm.auth.dto.UserInfoResponse;
import com.spm.auth.security.UserPrincipal;
import com.spm.user.service.UserAccountService;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    private final AuthenticationManager authenticationManager;
    private final UserAccountService userAccountService;
    private final JwtService jwtService;

    public AuthService(AuthenticationManager authenticationManager,
                       UserAccountService userAccountService,
                       JwtService jwtService) {
        this.authenticationManager = authenticationManager;
        this.userAccountService = userAccountService;
        this.jwtService = jwtService;
    }

    public LoginResponse login(LoginRequest request) {
        String normalizedUsername = request.username().trim().toLowerCase(java.util.Locale.ROOT);
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(normalizedUsername, request.password()));
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        String token = jwtService.generateToken(principal);
        return new LoginResponse(token, "Bearer", jwtService.getExpirationSeconds(), toUserInfo(principal));
    }

    /**
     * 每次 /me 都回查数据库，确保展示的是当前账号与角色，而不是前端缓存的旧值。
     */
    public UserInfoResponse currentUser(UserPrincipal principal) {
        UserPrincipal freshPrincipal = userAccountService.loadUserByUsername(principal.getUsername());
        return toUserInfo(freshPrincipal);
    }

    public UserInfoResponse register(RegisterRequest request) {
        UserPrincipal principal = userAccountService.registerStudent(
                request.username(), request.password(), request.displayName());
        return toUserInfo(principal);
    }

    private UserInfoResponse toUserInfo(UserPrincipal principal) {
        return new UserInfoResponse(
                principal.id(),
                principal.getUsername(),
                principal.displayName(),
                principal.roles());
    }
}
