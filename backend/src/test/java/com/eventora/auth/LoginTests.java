package com.eventora.auth;

import com.eventora.user.Role;
import com.eventora.user.UserAccount;
import com.eventora.user.UserRepository;
import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidators;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;

import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import javax.crypto.spec.SecretKeySpec;

import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(properties = {
        "app.jwt.secret-base64=" + LoginTests.TEST_SECRET,
        "app.jwt.expiration-seconds=3600",
        "app.jwt.issuer=https://eventora.local"
})
@AutoConfigureMockMvc
@Testcontainers
@ActiveProfiles("test")
class LoginTests {

    static final String TEST_SECRET =
            "MDEyMzQ1Njc4OWFiY2RlZjAxMjM0NTY3ODlhYmNkZWY=";

    private static final String ISSUER =
            "https://eventora.local";

    private static final String LOGIN_URL =
            "/api/auth/login";

    private static final String PASSWORD =
            "StrongPass123";

    @Container
    @ServiceConnection
    static PostgreSQLContainer<?> postgres =
            new PostgreSQLContainer<>("postgres:17-alpine");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    private UserAccount testUser;

    @BeforeEach
    void setUp() {

        testUser = createUser(Role.USER);
    }

    @Test
    void shouldLoginSuccessfullyAndReturnValidJwt()
            throws Exception {

        Instant beforeLogin = Instant.now().minusSeconds(2);

        String response = login(
                testUser.getEmail(),
                PASSWORD
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token").isNotEmpty())
                .andExpect(jsonPath("$.tokenType")
                        .value("Bearer"))
                .andExpect(jsonPath("$.expiresIn")
                        .value(3600))
                .andExpect(jsonPath("$.user.id")
                        .value(testUser.getId()))
                .andExpect(jsonPath("$.user.name")
                        .value(testUser.getName()))
                .andExpect(jsonPath("$.user.email")
                        .value(testUser.getEmail()))
                .andExpect(jsonPath("$.user.role")
                        .value("USER"))
                .andExpect(jsonPath("$.user.password")
                        .doesNotExist())
                .andExpect(jsonPath("$.user.passwordHash")
                        .doesNotExist())
                .andExpect(jsonPath("$.password")
                        .doesNotExist())
                .andExpect(jsonPath("$.passwordHash")
                        .doesNotExist())
                .andReturn()
                .getResponse()
                .getContentAsString();

        Jwt jwt = decodeToken(response);

        assertThat(jwt.getSubject())
                .isEqualTo(testUser.getEmail());

        assertThat(jwt.getClaimAsString("role"))
                .isEqualTo("USER");

        assertThat(jwt.getClaimAsString("iss"))
                .isEqualTo(ISSUER);

        assertThat(jwt.getHeaders().get("alg"))
                .isEqualTo("HS256");

        assertThat(jwt.getIssuedAt())
                .isNotNull()
                .isBetween(beforeLogin, Instant.now());

        assertThat(jwt.getExpiresAt())
                .isNotNull()
                .isAfter(Instant.now());

        assertThat(Duration.between(
                jwt.getIssuedAt(),
                jwt.getExpiresAt()
        )).isEqualTo(Duration.ofHours(1));

        assertThat(jwt.getClaims())
                .doesNotContainKeys(
                        "password",
                        "passwordHash",
                        "password_hash"
                );
    }

    @Test
    void shouldRejectIncorrectPassword() throws Exception {

        login(
                testUser.getEmail(),
                "WrongPassword123"
        )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail")
                        .value("Invalid email or password"))
                .andExpect(jsonPath("$.token")
                        .doesNotExist());
    }

    @Test
    void shouldRejectUnregisteredEmail() throws Exception {

        login(
                "unknown-" + UUID.randomUUID()
                        + "@example.com",
                PASSWORD
        )
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail")
                        .value("Invalid email or password"))
                .andExpect(jsonPath("$.token")
                        .doesNotExist());
    }

    @Test
    void shouldAllowCaseInsensitiveEmailLogin()
            throws Exception {

        login(
                testUser.getEmail()
                        .toUpperCase(Locale.ROOT),
                PASSWORD
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.token")
                        .isNotEmpty())
                .andExpect(jsonPath("$.user.email")
                        .value(testUser.getEmail()));
    }

    @Test
    void shouldRejectInvalidEmailFormat() throws Exception {

        login(
                "invalid-email",
                PASSWORD
        )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.email")
                        .isNotEmpty());
    }

    @Test
    void shouldRejectBlankPassword() throws Exception {

        login(
                testUser.getEmail(),
                ""
        )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.password")
                        .isNotEmpty());
    }

    @Test
    void shouldRejectPasswordExceedingBcryptByteLimit()
            throws Exception {

        login(
                testUser.getEmail(),
                "é".repeat(40)
        )
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail")
                        .isNotEmpty())
                .andExpect(jsonPath("$.token")
                        .doesNotExist());
    }

    @Test
    void shouldIncludeAdminRoleInJwt() throws Exception {

        UserAccount admin = createUser(Role.ADMIN);

        String response = login(
                admin.getEmail(),
                PASSWORD
        )
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.role")
                        .value("ADMIN"))
                .andReturn()
                .getResponse()
                .getContentAsString();

        Jwt jwt = decodeToken(response);

        assertThat(jwt.getSubject())
                .isEqualTo(admin.getEmail());

        assertThat(jwt.getClaimAsString("role"))
                .isEqualTo("ADMIN");
    }

    private UserAccount createUser(Role role) {

        String email = UUID.randomUUID()
                + "@example.com";

        UserAccount user = new UserAccount(
                "Test " + role.name(),
                email,
                passwordEncoder.encode(PASSWORD),
                role
        );

        return userRepository.saveAndFlush(user);
    }

    private ResultActions login(
            String email,
            String password
    ) throws Exception {

        String requestBody = objectMapper.writeValueAsString(
                Map.of(
                        "email", email,
                        "password", password
                )
        );

        return mockMvc.perform(
                post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody)
        );
    }

    private Jwt decodeToken(String response)
            throws Exception {

        String token = objectMapper
                .readTree(response)
                .get("token")
                .asText();

        byte[] secretBytes = Base64
                .getDecoder()
                .decode(TEST_SECRET);

        SecretKeySpec secretKey = new SecretKeySpec(
                secretBytes,
                "HmacSHA256"
        );

        NimbusJwtDecoder decoder = NimbusJwtDecoder
                .withSecretKey(secretKey)
                .macAlgorithm(MacAlgorithm.HS256)
                .build();

        decoder.setJwtValidator(
                JwtValidators.createDefaultWithIssuer(ISSUER)
        );

        return decoder.decode(token);
    }
}