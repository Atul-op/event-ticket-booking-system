package com.eventora.auth;

import com.eventora.auth.dto.RegisterRequest;
import com.eventora.auth.dto.RegisterResponse;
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

    public AuthService(
            UserRepository userRepository,
            PasswordEncoder passwordEncoder
    ) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public RegisterResponse register(RegisterRequest request) {

        String email = request.email()
                .trim()
                .toLowerCase(Locale.ROOT);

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

        return new RegisterResponse(
                savedUser.getId(),
                savedUser.getName(),
                savedUser.getEmail(),
                savedUser.getRole()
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