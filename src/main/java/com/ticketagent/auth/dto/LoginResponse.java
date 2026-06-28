package com.ticketagent.auth.dto;

public record LoginResponse(
        String token,
        String role,
        String nickname
) {
}
