package com.ticketagent.auth.controller;

import com.ticketagent.auth.dto.LoginRequest;
import com.ticketagent.auth.dto.LoginResponse;
import com.ticketagent.auth.entity.SysUser;
import com.ticketagent.auth.repository.SysUserRepository;
import com.ticketagent.auth.service.AuthService;
import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import com.ticketagent.common.R;
import jakarta.validation.Valid;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    private final AuthService authService;
    private final SysUserRepository userRepository;

    public AuthController(AuthService authService, SysUserRepository userRepository) {
        this.authService = authService;
        this.userRepository = userRepository;
    }

    @PostMapping("/login")
    public R<LoginResponse> login(@Valid @RequestBody LoginRequest request) {
        return R.ok(authService.login(request));
    }

    @GetMapping("/me")
    public R<Map<String, Object>> me(Authentication authentication) {
        Long userId = (Long) authentication.getPrincipal();
        SysUser user = userRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.NOT_FOUND));
        return R.ok(Map.of(
                "id", user.getId(),
                "username", user.getUsername(),
                "role", user.getRole().name(),
                "nickname", user.getNickname()
        ));
    }
}
