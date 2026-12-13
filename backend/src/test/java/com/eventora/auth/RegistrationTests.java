package com.eventora.auth;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
class RegistrationTests {

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private static final String REGISTER_URL =
            "/api/auth/register";

    @Test
    void shouldRegisterUserSuccessfully() throws Exception {

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "name": "Test User",
                                "email": "success@example.com",
                                "password": "StrongPass123"
                            }
                            """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").isNumber())
                .andExpect(jsonPath("$.name").value("Test User"))
                .andExpect(jsonPath("$.email")
                        .value("success@example.com"))
                .andExpect(jsonPath("$.role").value("USER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist());

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email = ?",
                Integer.class,
                "success@example.com"
        );

        assertThat(count).isEqualTo(1);
    }

    @Test
    void shouldStoreHashedPasswordInsteadOfPlainText()
            throws Exception {

        String password = "StrongPass123";

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "name": "Hash Test",
                                "email": "hash@example.com",
                                "password": "StrongPass123"
                            }
                            """))
                .andExpect(status().isCreated());

        String storedPassword = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM users WHERE email = ?",
                String.class,
                "hash@example.com"
        );

        assertThat(storedPassword)
                .isNotEqualTo(password);

        assertThat(new BCryptPasswordEncoder()
                .matches(password, storedPassword))
                .isTrue();
    }

    @Test
    void shouldRejectDuplicateEmailRegardlessOfCase()
            throws Exception {

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "name": "First User",
                                "email": "Duplicate@example.com",
                                "password": "StrongPass123"
                            }
                            """))
                .andExpect(status().isCreated());

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "name": "Second User",
                                "email": "duplicate@example.com",
                                "password": "AnotherPass123"
                            }
                            """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").isNotEmpty());

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM users WHERE email = ?",
                Integer.class,
                "duplicate@example.com"
        );

        assertThat(count).isEqualTo(1);
    }

    @Test
    void shouldRejectInvalidEmail() throws Exception {

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "name": "Test User",
                                "email": "invalid-email",
                                "password": "StrongPass123"
                            }
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email").isNotEmpty());
    }

    @Test
    void shouldRejectShortPassword() throws Exception {

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "name": "Test User",
                                "email": "short@example.com",
                                "password": "123"
                            }
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password")
                        .isNotEmpty());
    }

    @Test
    void shouldRejectBlankName() throws Exception {

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "name": "",
                                "email": "blank@example.com",
                                "password": "StrongPass123"
                            }
                            """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.name").isNotEmpty());
    }

    @Test
    void shouldRejectPasswordExceedingBcryptByteLimit()
            throws Exception {

        String password = "é".repeat(40);

        String body = """
                {
                    "name": "Test User",
                    "email": "long@example.com",
                    "password": "%s"
                }
                """.formatted(password);

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").isNotEmpty());
    }

    @Test
    void shouldPreventRegistrationAsAdmin() throws Exception {

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {
                                "name": "Test User",
                                "email": "admin-attempt@example.com",
                                "password": "StrongPass123",
                                "role": "ADMIN"
                            }
                            """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.role").value("USER"));

        String role = jdbcTemplate.queryForObject(
                "SELECT role FROM users WHERE email = ?",
                String.class,
                "admin-attempt@example.com"
        );

        assertThat(role).isEqualTo("USER");
    }
}