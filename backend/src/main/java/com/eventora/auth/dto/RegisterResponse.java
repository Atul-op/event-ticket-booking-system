package com.eventora.auth.dto;

import com.eventora.user.Role;

public record RegisterResponse(
        Long id,
        String name,
        String email,
        Role role
) {
}