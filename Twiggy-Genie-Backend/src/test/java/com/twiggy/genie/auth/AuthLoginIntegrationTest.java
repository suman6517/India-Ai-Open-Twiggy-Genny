package com.twiggy.genie.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.RefreshToken;
import com.twiggy.genie.enums.AccountStatus;
import com.twiggy.genie.enums.UserRole;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.RefreshTokenFamilyRepository;
import com.twiggy.genie.repository.RefreshTokenRepository;
import com.twiggy.genie.security.JwtConfig;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Duration;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class AuthLoginIntegrationTest {

    @Container
    @ServiceConnection
    static final PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:16-alpine");

    @DynamicPropertySource
    static void registerDatasourceProperties(DynamicPropertyRegistry registry) {
        registry.add("DB_USERNAME", postgres::getUsername);
        registry.add("DB_PASSWORD", postgres::getPassword);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    private static final String LOGIN_URL = "/api/v1/auth/login";
    private static final String PASSWORD = "StrongPassword123!";
    private static final String ISSUER = "twiggy-genie";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private RefreshTokenFamilyRepository refreshTokenFamilyRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtDecoder jwtDecoder;
    @Autowired private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void cleanDatabase() {
        jdbcTemplate.execute("""
                TRUNCATE TABLE order_item_allergens, order_status_history, order_items,
                    customer_orders, cart_items, carts, dish_allergens, dishes, restaurants,
                    user_allergens, user_roles, user_profiles, delivery_addresses,
                    refresh_tokens, refresh_token_families, dataset_import_runs, app_users
                CASCADE
                """);
    }

    @Test
    @DisplayName("Login issues a valid access JWT and a securely persisted refresh token")
    void successfulLoginIssuesTokens() throws Exception {
        AppUser user = createUser("login@example.com", PASSWORD, AccountStatus.ACTIVE);
        Instant beforeLogin = Instant.now();

        JsonNode data = loginSuccess("login@example.com", PASSWORD);
        Instant afterLogin = Instant.now();

        assertThat(data.get("tokenType").asString()).isEqualTo("Bearer");
        assertThat(data.get("expiresIn").asLong()).isEqualTo(900);
        String accessToken = data.get("accessToken").asString();
        String rawRefreshToken = data.get("refreshToken").asString();

        Jwt jwt = jwtDecoder.decode(accessToken);
        assertThat(jwt.getSubject()).isEqualTo(user.getId().toString());
        assertThat(jwt.getClaimAsStringList("roles")).containsExactly(UserRole.ROLE_CUSTOMER.name());
        assertThat(jwt.getClaimAsString("iss")).isEqualTo(ISSUER);
        assertThat(jwt.getIssuedAt()).isNotNull();
        assertThat(jwt.getExpiresAt()).isNotNull();
        assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()))
                .isEqualTo(Duration.ofMinutes(15));
        assertThat(jwt.getId()).isNotBlank();
        assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");

        int signatureStart = accessToken.lastIndexOf('.') + 1;
        char replacement = accessToken.charAt(signatureStart) == 'A' ? 'B' : 'A';
        String tampered = accessToken.substring(0, signatureStart)
                + replacement
                + accessToken.substring(signatureStart + 1);
        assertThatThrownBy(() -> jwtDecoder.decode(tampered))
                .isInstanceOf(JwtException.class);

        assertThat(rawRefreshToken)
                .matches("^[A-Za-z0-9_-]{43}$")
                .doesNotContain("=");
        String hash = sha256Hex(rawRefreshToken);
        assertThat(hash).hasSize(64).matches("^[0-9a-f]{64}$");
        assertThat(refreshTokenRepository.findByTokenHash(rawRefreshToken)).isEmpty();

        RefreshToken stored = refreshTokenRepository.findByTokenHash(hash).orElseThrow();
        assertThat(stored.getExpiresAt()).isBetween(
                beforeLogin.plus(Duration.ofDays(7)).minusSeconds(2),
                afterLogin.plus(Duration.ofDays(7)).plusSeconds(2));

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT user_id, family_id, jti FROM refresh_tokens WHERE token_hash = ?", hash);
        assertThat(row.get("user_id")).isEqualTo(user.getId());
        UUID familyId = (UUID) row.get("family_id");
        assertThat(jdbcTemplate.queryForObject(
                "SELECT user_id FROM refresh_token_families WHERE id = ?", UUID.class, familyId))
                .isEqualTo(user.getId());
        assertThat((String) row.get("jti")).isNotBlank().isNotEqualTo(rawRefreshToken);
    }

    @Test
    @DisplayName("Incorrect password and unknown email return the same generic 401")
    void invalidCredentialsReturnGenericUnauthorized() throws Exception {
        createUser("known@example.com", PASSWORD, AccountStatus.ACTIVE);

        MvcResult wrongPassword = mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("known@example.com", "WrongPassword123!")))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Invalid email or password"))
                .andReturn();

        MvcResult unknownEmail = mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("unknown@example.com", PASSWORD)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"))
                .andReturn();

        assertThat(wrongPassword.getResponse().getContentAsString())
                .isEqualTo(unknownEmail.getResponse().getContentAsString());
        assertThat(refreshTokenRepository.count()).isZero();
        assertThat(refreshTokenFamilyRepository.count()).isZero();
    }

    @Test
    @DisplayName("Disabled accounts cannot log in and receive no refresh tokens")
    void disabledAccountCannotLogin() throws Exception {
        createUser("disabled@example.com", PASSWORD, AccountStatus.DISABLED);

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("disabled@example.com", PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Account is not available"));

        assertThat(refreshTokenRepository.count()).isZero();
        assertThat(refreshTokenFamilyRepository.count()).isZero();
    }

    @Test
    @DisplayName("Locked accounts cannot log in and receive no refresh tokens")
    void lockedAccountCannotLogin() throws Exception {
        createUser("locked@example.com", PASSWORD, AccountStatus.LOCKED);

        mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("locked@example.com", PASSWORD)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Account is not available"));

        assertThat(refreshTokenRepository.count()).isZero();
        assertThat(refreshTokenFamilyRepository.count()).isZero();
    }

    @Test
    @DisplayName("Email is trimmed and lowercased during login")
    void emailNormalizationWorks() throws Exception {
        createUser("normalized@example.com", PASSWORD, AccountStatus.ACTIVE);

        JsonNode data = loginSuccess("  Normalized@Example.COM  ", PASSWORD);
        assertThat(data.get("accessToken").asString()).isNotBlank();
    }

    @Test
    @DisplayName("Separate logins create separate refresh-token families")
    void separateLoginsCreateSeparateFamilies() throws Exception {
        createUser("families@example.com", PASSWORD, AccountStatus.ACTIVE);

        String firstRefresh = loginSuccess("families@example.com", PASSWORD)
                .get("refreshToken").asString();
        String secondRefresh = loginSuccess("families@example.com", PASSWORD)
                .get("refreshToken").asString();

        assertThat(firstRefresh).isNotEqualTo(secondRefresh);
        assertThat(refreshTokenRepository.count()).isEqualTo(2);
        assertThat(refreshTokenFamilyRepository.count()).isEqualTo(2);
        List<UUID> familyIds = jdbcTemplate.queryForList(
                "SELECT id FROM refresh_token_families", UUID.class);
        assertThat(familyIds).doesNotHaveDuplicates();
    }

    @Test
    @DisplayName("Missing JWT secret fails startup safely")
    void missingJwtSecretFailsSafely() {
        new ApplicationContextRunner()
                .withUserConfiguration(JwtConfig.class)
                .withPropertyValues(
                        "twiggy.security.jwt.issuer=test-issuer",
                        "twiggy.security.jwt.access-token-expiration=15m",
                        "twiggy.security.jwt.refresh-token-expiration=7d")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context).getFailure()
                            .hasMessageContaining("JWT secret is not configured");
                });
    }

    @Test
    @DisplayName("Malformed JWT configuration is rejected")
    void malformedJwtConfigurationIsRejected() {
        assertJwtConfigFails("%%%not-base64%%%", "JWT_SECRET must be valid Base64");
        assertJwtConfigFails("c2hvcnQ=",
                "JWT_SECRET must decode to at least 32 bytes (256 bits) for HS256");
    }

    private void assertJwtConfigFails(String secret, String expectedMessage) {
        new ApplicationContextRunner()
                .withUserConfiguration(JwtConfig.class)
                .withPropertyValues(
                        "twiggy.security.jwt.secret=" + secret,
                        "twiggy.security.jwt.issuer=test-issuer",
                        "twiggy.security.jwt.access-token-expiration=15m",
                        "twiggy.security.jwt.refresh-token-expiration=7d")
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context).getFailure()
                            .hasMessageContaining(expectedMessage);
                });
    }

    private AppUser createUser(String email, String rawPassword, AccountStatus status) {
        Instant now = Instant.now();
        AppUser user = new AppUser(
                UUID.randomUUID(),
                email,
                passwordEncoder.encode(rawPassword),
                "Login User",
                null,
                status,
                false,
                now,
                now);
        user.addRole(UserRole.ROLE_CUSTOMER);
        return appUserRepository.saveAndFlush(user);
    }

    private JsonNode loginSuccess(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(email, password)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Login successful"))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
    }

    private String loginJson(String email, String password) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("password", password);
        return objectMapper.writeValueAsString(body);
    }

    private static String sha256Hex(String value) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        return java.util.HexFormat.of().formatHex(
                digest.digest(value.getBytes(StandardCharsets.UTF_8)));
    }
}
