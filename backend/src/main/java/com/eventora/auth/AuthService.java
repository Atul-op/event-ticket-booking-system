package com.eventora.auth;

import com.eventora.auth.dto.LoginRequest;
import com.eventora.auth.dto.LoginResponse;
import com.eventora.auth.dto.RegisterRequest;
import com.eventora.auth.dto.RegisterResponse;
import com.eventora.security.JwtService;
import com.eventora.user.Role;
import com.eventora.user.UserAccount;
import com.eventora.user.UserRepository;

import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.util.Locale;

@Service
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    private final String dummyPasswordHash;

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder,
            JwtService jwtService
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;

        this.dummyPasswordHash = passwordEncoder.encode(
                "dummy-password-for-timing-protection"
        );
    }

    // User registration

    @Transactional
    public RegisterResponse register(RegisterRequest request) {

        String email = normalizeEmail(request.email());

        if (userRepository.existsByEmail(email)) {
            throw duplicateEmailException();
        }

        validatePasswordLength(request.password());

        String passwordHash = passwordEncoder.encode(
                request.password()
        );

        UserAccount user = new UserAccount(
                request.name().trim(),
                email,
                passwordHash,
                Role.USER
        );

        UserAccount savedUser;

        try {

            savedUser = userRepository.saveAndFlush(user);

        } catch (DataIntegrityViolationException exception) {

            if (isDuplicateEmailViolation(exception)) {
                throw duplicateEmailException();
            }

            throw exception;
        }

        return toUserResponse(savedUser);
    }

    // User authentication

    @Transactional(readOnly = true)
    public LoginResponse login(LoginRequest request) {

        validatePasswordLength(request.password());

        String email = normalizeEmail(request.email());

        UserAccount user = userRepository
                .findByEmail(email)
                .orElse(null);

        String passwordHash = user == null
                ? dummyPasswordHash
                : user.getPasswordHash();

        boolean passwordMatches = passwordEncoder.matches(
                request.password(),
                passwordHash
        );

        if (user == null || !passwordMatches) {
            throw invalidCredentialsException();
        }

        String token = jwtService.generateToken(user);

        return new LoginResponse(
                token,
                "Bearer",
                jwtService.getExpirationSeconds(),
                toUserResponse(user)
        );
    }

    // Common helper methods

    private String normalizeEmail(String email) {

        return email.trim()
                .toLowerCase(Locale.ROOT);
    }

    private RegisterResponse toUserResponse(UserAccount user) {

        return new RegisterResponse(
                user.getId(),
                user.getName(),
                user.getEmail(),
                user.getRole()
        );
    }

    private void validatePasswordLength(String password) {

        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Password cannot exceed 72 UTF-8 bytes"
            );
        }
    }

    private ResponseStatusException invalidCredentialsException() {

        return new ResponseStatusException(
                HttpStatus.UNAUTHORIZED,
                "Invalid email or password"
        );
    }

    private ResponseStatusException duplicateEmailException() {

        return new ResponseStatusException(
                HttpStatus.CONFLICT,
                "An account with this email already exists"
        );
    }

    private boolean isDuplicateEmailViolation(Throwable error) {

        Throwable cause = error;

        while (cause != null) {

            if (cause instanceof ConstraintViolationException violation
                    && "uk_users_email".equalsIgnoreCase(
                    violation.getConstraintName()
            )) {

                return true;
            }

            cause = cause.getCause();
        }

        return false;
    }
}