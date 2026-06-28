package com.ticketagent.auth.service;

import com.ticketagent.auth.dto.LoginRequest;
import com.ticketagent.auth.dto.LoginResponse;
import com.ticketagent.auth.entity.Role;
import com.ticketagent.auth.entity.SysUser;
import com.ticketagent.auth.repository.SysUserRepository;
import com.ticketagent.auth.util.JwtUtil;
import com.ticketagent.common.BusinessException;
import com.ticketagent.common.ErrorCode;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AuthServiceTest {

    @Mock private SysUserRepository userRepository;
    @Mock private PasswordEncoder passwordEncoder;
    @Mock private JwtUtil jwtUtil;

    private AuthService authService;

    @BeforeEach
    void setUp() {
        authService = new AuthService(userRepository, passwordEncoder, jwtUtil);
    }

    private SysUser activeUser() {
        SysUser user = new SysUser();
        user.setId(1L);
        user.setUsername("user1");
        user.setPassword("$2a$10$hashed");
        user.setRole(Role.USER);
        user.setNickname("测试用户");
        user.setStatus("ACTIVE");
        return user;
    }

    // ========== 成功路径 ==========

    @Test
    void login_success_returnsTokenAndRole() {
        SysUser user = activeUser();
        when(userRepository.findByUsername("user1")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("pass123", user.getPassword())).thenReturn(true);
        when(jwtUtil.generateToken(1L, "user1", "USER")).thenReturn("jwt-token");

        LoginResponse resp = authService.login(new LoginRequest("user1", "pass123"));

        assertThat(resp.token()).isEqualTo("jwt-token");
        assertThat(resp.role()).isEqualTo("USER");
        assertThat(resp.nickname()).isEqualTo("测试用户");
    }

    // ========== 用户不存在 ==========

    @Test
    void login_userNotFound_throwsAuthFailed() {
        when(userRepository.findByUsername("unknown")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> authService.login(new LoginRequest("unknown", "pass")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AUTH_FAILED);
    }

    // ========== 用户已禁用 ==========

    @Test
    void login_disabledUser_throwsAuthFailed() {
        SysUser user = activeUser();
        user.setStatus("DISABLED");
        when(userRepository.findByUsername("user1")).thenReturn(Optional.of(user));

        assertThatThrownBy(() -> authService.login(new LoginRequest("user1", "pass123")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AUTH_FAILED);
    }

    // ========== 密码错误 ==========

    @Test
    void login_wrongPassword_throwsAuthFailed() {
        SysUser user = activeUser();
        when(userRepository.findByUsername("user1")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("wrong", user.getPassword())).thenReturn(false);

        assertThatThrownBy(() -> authService.login(new LoginRequest("user1", "wrong")))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.AUTH_FAILED);
    }

    // ========== 不同角色登录 ==========

    @Test
    void login_agentRole_returnsAgentRole() {
        SysUser user = activeUser();
        user.setUsername("agent1");
        user.setRole(Role.AGENT);
        when(userRepository.findByUsername("agent1")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("pass", user.getPassword())).thenReturn(true);
        when(jwtUtil.generateToken(1L, "agent1", "AGENT")).thenReturn("agent-token");

        LoginResponse resp = authService.login(new LoginRequest("agent1", "pass"));

        assertThat(resp.role()).isEqualTo("AGENT");
        assertThat(resp.token()).isEqualTo("agent-token");
    }

    @Test
    void login_adminRole_returnsAdminRole() {
        SysUser user = activeUser();
        user.setUsername("admin1");
        user.setRole(Role.ADMIN);
        when(userRepository.findByUsername("admin1")).thenReturn(Optional.of(user));
        when(passwordEncoder.matches("pass", user.getPassword())).thenReturn(true);
        when(jwtUtil.generateToken(1L, "admin1", "ADMIN")).thenReturn("admin-token");

        LoginResponse resp = authService.login(new LoginRequest("admin1", "pass"));

        assertThat(resp.role()).isEqualTo("ADMIN");
        assertThat(resp.token()).isEqualTo("admin-token");
    }
}
