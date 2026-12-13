package com.eventora.auth.dto;

public record LoginResponse(

        String token,

        String tokenType,

        long expiresIn,

        RegisterResponse user

) {
}