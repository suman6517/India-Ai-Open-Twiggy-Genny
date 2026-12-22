package com.twiggy.genie.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.auth.service.RefreshTokenService;
import com.twiggy.genie.auth.service.RefreshTokenService.RefreshOutcome;
import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.enums.AccountStatus;
import com.twiggy.genie.enums.UserRole;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.RefreshTokenFamilyRepository;
import com.twiggy.genie.repository.RefreshTokenRepository;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class RefreshTokenRotationIntegrationTest {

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

    private static final String PASSWORD = "StrongPassword123!";
    private static final String LOGIN_URL = "/api/v1/auth/login";
    private static final String REFRESH_URL = "/api/v1/auth/refresh";
    private static final String LOGOUT_URL = "/api/v1/auth/logout";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private RefreshTokenRepository refreshTokenRepository;
    @Autowired private RefreshTokenFamilyRepository refreshTokenFamilyRepository;
    @Autowired private RefreshTokenService refreshTokenService;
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
    @DisplayName("Valid refresh rotates the token, links the chain, and keeps the family active")
    void validRefreshRotatesToken() throws Exception {
        AppUser user = createUser("rotate@example.com", AccountStatus.ACTIVE);
        JsonNode session = login("rotate@example.com");
        String oldRefresh = session.get("refreshToken").asString();
        UUID familyId = familyId(oldRefresh);
        UUID oldTokenId = tokenId(oldRefresh);

        JsonNode rotated = refreshSuccess(oldRefresh);
        String newRefresh = rotated.get("refreshToken").asString();
        String newAccess = rotated.get("accessToken").asString();

        assertThat(newRefresh)
                .isNotEqualTo(oldRefresh)
                .matches("^[A-Za-z0-9_-]{43}$");
        assertThat(rotated.get("tokenType").asString()).isEqualTo("Bearer");
        assertThat(rotated.get("expiresIn").asLong()).isEqualTo(900);
        assertThat(jwtDecoder.decode(newAccess).getSubject()).isEqualTo(user.getId().toString());

        UUID newTokenId = tokenId(newRefresh);
        assertThat(newTokenId).isNotEqualTo(oldTokenId);
        assertThat(familyId(newRefresh)).isEqualTo(familyId);
        assertThat(isTokenRevoked(oldRefresh)).isTrue();
        assertThat(tokenRevokeReason(oldRefresh)).isEqualTo("ROTATED");
        assertThat(hasBeenUsed(oldRefresh)).isTrue();
        assertThat(replacedByTokenId(oldRefresh)).isEqualTo(newTokenId);
        assertThat(parentTokenId(newRefresh)).isEqualTo(oldTokenId);
        assertThat(isFamilyRevoked(familyId)).isFalse();
        assertThat(activeTokenCount(familyId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM refresh_tokens WHERE token_hash IN (?, ?)",
                Long.class, oldRefresh, newRefresh)).isZero();
    }

    @Test
    @DisplayName("Refresh response exposes no hash, JTI or internal identifiers")
    void refreshResponseHasNoSensitiveFields() throws Exception {
        createUser("response@example.com", AccountStatus.ACTIVE);
        String raw = login("response@example.com").get("refreshToken").asString();

        refresh(raw)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Token refreshed successfully"))
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.data.refreshToken").isNotEmpty())
                .andExpect(jsonPath("$.data.tokenHash").doesNotExist())
                .andExpect(jsonPath("$.data.jti").doesNotExist())
                .andExpect(jsonPath("$.data.familyId").doesNotExist())
                .andExpect(jsonPath("$.data.userId").doesNotExist())
                .andExpect(jsonPath("$.data.password").doesNotExist());
    }

    @Test
    @DisplayName("Unknown and blank refresh tokens are rejected")
    void unknownAndBlankTokenRejected() throws Exception {
        refresh("A".repeat(43))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid refresh token"));

        mockMvc.perform(post(REFRESH_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(refreshJson("")))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Expired refresh token is rejected without issuing a replacement")
    void expiredTokenRejected() throws Exception {
        createUser("expired@example.com", AccountStatus.ACTIVE);
        String raw = login("expired@example.com").get("refreshToken").asString();
        jdbcTemplate.update("""
                UPDATE refresh_tokens
                SET issued_at = NOW() - INTERVAL '2 hours',
                    expires_at = NOW() - INTERVAL '1 hour'
                WHERE token_hash = ?
                """, sha256Hex(raw));

        refresh(raw).andExpect(status().isUnauthorized());
        assertThat(refreshTokenRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Revoked family is rejected")
    void revokedFamilyRejected() throws Exception {
        createUser("family@example.com", AccountStatus.ACTIVE);
        String raw = login("family@example.com").get("refreshToken").asString();
        UUID familyId = familyId(raw);
        jdbcTemplate.update("""
                UPDATE refresh_token_families SET revoked_at = NOW(), revoke_reason = 'TEST'
                WHERE id = ?
                """, familyId);

        refresh(raw).andExpect(status().isUnauthorized());
        assertThat(refreshTokenRepository.count()).isEqualTo(1);
        assertThat(isFamilyRevoked(familyId)).isTrue();
    }

    @Test
    @DisplayName("Reuse of a rotated token revokes the family and commits despite the 401")
    void reuseOfRotatedTokenRevokesFamily() throws Exception {
        createUser("reuse@example.com", AccountStatus.ACTIVE);
        String first = login("reuse@example.com").get("refreshToken").asString();
        UUID familyId = familyId(first);
        String second = refreshSuccess(first).get("refreshToken").asString();

        refresh(first)
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid refresh token"));

        // Read after the HTTP error: the revocation must not have rolled back.
        assertThat(isFamilyRevoked(familyId)).isTrue();
        assertThat(familyRevokeReason(familyId)).isEqualTo("REUSE_DETECTED");
        assertThat(activeTokenCount(familyId)).isZero();
        assertThat(jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM refresh_tokens
                WHERE family_id = ? AND revoked_at IS NOT NULL
                """, Long.class, familyId)).isEqualTo(2);

        refresh(second).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Disabled account cannot refresh")
    void disabledAccountCannotRefresh() throws Exception {
        AppUser user = createUser("disabled-refresh@example.com", AccountStatus.ACTIVE);
        String raw = login("disabled-refresh@example.com").get("refreshToken").asString();
        user.updateStatus(AccountStatus.DISABLED);
        appUserRepository.saveAndFlush(user);

        refresh(raw)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Account is not available"));
        assertThat(refreshTokenRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Locked account cannot refresh")
    void lockedAccountCannotRefresh() throws Exception {
        AppUser user = createUser("locked-refresh@example.com", AccountStatus.ACTIVE);
        String raw = login("locked-refresh@example.com").get("refreshToken").asString();
        user.updateStatus(AccountStatus.LOCKED);
        appUserRepository.saveAndFlush(user);

        refresh(raw)
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.message").value("Account is not available"));
        assertThat(refreshTokenRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Logout revokes only its family and is idempotent")
    void logoutRevokesOnlyOwnFamilyAndIsIdempotent() throws Exception {
        createUser("logout@example.com", AccountStatus.ACTIVE);
        JsonNode firstSession = login("logout@example.com");
        JsonNode secondSession = login("logout@example.com");
        String firstAccess = firstSession.get("accessToken").asString();
        String firstRefresh = firstSession.get("refreshToken").asString();
        String secondRefresh = secondSession.get("refreshToken").asString();
        UUID firstFamily = familyId(firstRefresh);
        UUID secondFamily = familyId(secondRefresh);

        logout(firstAccess, firstRefresh).andExpect(status().isOk());
        assertThat(isFamilyRevoked(firstFamily)).isTrue();
        assertThat(activeTokenCount(firstFamily)).isZero();
        assertThat(isFamilyRevoked(secondFamily)).isFalse();
        assertThat(activeTokenCount(secondFamily)).isEqualTo(1);

        // Repeated logout for the same already-revoked family is idempotent.
        logout(firstAccess, firstRefresh).andExpect(status().isOk());
        assertThat(isFamilyRevoked(firstFamily)).isTrue();

        // Another login session remains usable.
        refreshSuccess(secondRefresh);
    }

    @Test
    @DisplayName("Logout rejects a refresh token owned by another user")
    void logoutRejectsAnotherUsersToken() throws Exception {
        createUser("owner@example.com", AccountStatus.ACTIVE);
        createUser("other@example.com", AccountStatus.ACTIVE);
        JsonNode ownerSession = login("owner@example.com");
        JsonNode otherSession = login("other@example.com");
        String ownerAccess = ownerSession.get("accessToken").asString();
        String otherRefresh = otherSession.get("refreshToken").asString();
        UUID otherFamily = familyId(otherRefresh);

        logout(ownerAccess, otherRefresh).andExpect(status().isForbidden());

        assertThat(isFamilyRevoked(otherFamily)).isFalse();
        refreshSuccess(otherRefresh);
    }

    @Test
    @DisplayName("Concurrent refresh attempts cannot both succeed")
    void concurrentRefreshOnlyOneSucceeds() throws Exception {
        createUser("concurrent@example.com", AccountStatus.ACTIVE);
        String raw = login("concurrent@example.com").get("refreshToken").asString();
        UUID familyId = familyId(raw);

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<RefreshOutcome> attempt = () -> {
            start.await();
            return refreshTokenService.rotate(raw);
        };
        try {
            Future<RefreshOutcome> first = executor.submit(attempt);
            Future<RefreshOutcome> second = executor.submit(attempt);
            start.countDown();
            RefreshOutcome firstOutcome = first.get(30, TimeUnit.SECONDS);
            RefreshOutcome secondOutcome = second.get(30, TimeUnit.SECONDS);

            long successes = Stream.of(firstOutcome, secondOutcome)
                    .filter(RefreshOutcome.Success.class::isInstance).count();
            long reuses = Stream.of(firstOutcome, secondOutcome)
                    .filter(RefreshOutcome.ReuseDetected.class::isInstance).count();
            assertThat(successes).isEqualTo(1);
            assertThat(reuses).isEqualTo(1);
            assertThat(isFamilyRevoked(familyId)).isTrue();
        } finally {
            executor.shutdownNow();
        }
    }

    private ResultActions refresh(String rawToken) throws Exception {
        return mockMvc.perform(post(REFRESH_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(refreshJson(rawToken)));
    }

    private JsonNode refreshSuccess(String rawToken) throws Exception {
        MvcResult result = refresh(rawToken)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Token refreshed successfully"))
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
    }

    private ResultActions logout(String accessToken, String rawRefreshToken) throws Exception {
        return mockMvc.perform(post(LOGOUT_URL)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                .contentType(MediaType.APPLICATION_JSON)
                .content(refreshJson(rawRefreshToken)));
    }

    private AppUser createUser(String email, AccountStatus status) {
        Instant now = Instant.now();
        AppUser user = new AppUser(
                UUID.randomUUID(),
                email,
                passwordEncoder.encode(PASSWORD),
                "Refresh User",
                null,
                status,
                false,
                now,
                now);
        user.addRole(UserRole.ROLE_CUSTOMER);
        return appUserRepository.saveAndFlush(user);
    }

    private JsonNode login(String email) throws Exception {
        MvcResult result = mockMvc.perform(post(LOGIN_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of(
                                "email", email, "password", PASSWORD))))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
    }

    private String refreshJson(String rawToken) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("refreshToken", rawToken);
        return objectMapper.writeValueAsString(body);
    }

    private UUID tokenId(String rawToken) {
        return jdbcTemplate.queryForObject(
                "SELECT id FROM refresh_tokens WHERE token_hash = ?",
                UUID.class, sha256Hex(rawToken));
    }

    private UUID familyId(String rawToken) {
        return jdbcTemplate.queryForObject(
                "SELECT family_id FROM refresh_tokens WHERE token_hash = ?",
                UUID.class, sha256Hex(rawToken));
    }

    private UUID parentTokenId(String rawToken) {
        return jdbcTemplate.queryForObject(
                "SELECT parent_token_id FROM refresh_tokens WHERE token_hash = ?",
                UUID.class, sha256Hex(rawToken));
    }

    private UUID replacedByTokenId(String rawToken) {
        return jdbcTemplate.queryForObject(
                "SELECT replaced_by_token_id FROM refresh_tokens WHERE token_hash = ?",
                UUID.class, sha256Hex(rawToken));
    }

    private boolean isTokenRevoked(String rawToken) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT revoked_at IS NOT NULL FROM refresh_tokens WHERE token_hash = ?",
                Boolean.class, sha256Hex(rawToken)));
    }

    private boolean hasBeenUsed(String rawToken) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT used_at IS NOT NULL FROM refresh_tokens WHERE token_hash = ?",
                Boolean.class, sha256Hex(rawToken)));
    }

    private String tokenRevokeReason(String rawToken) {
        return jdbcTemplate.queryForObject(
                "SELECT revoke_reason FROM refresh_tokens WHERE token_hash = ?",
                String.class, sha256Hex(rawToken));
    }

    private boolean isFamilyRevoked(UUID familyId) {
        return Boolean.TRUE.equals(jdbcTemplate.queryForObject(
                "SELECT revoked_at IS NOT NULL FROM refresh_token_families WHERE id = ?",
                Boolean.class, familyId));
    }

    private String familyRevokeReason(UUID familyId) {
        return jdbcTemplate.queryForObject(
                "SELECT revoke_reason FROM refresh_token_families WHERE id = ?",
                String.class, familyId);
    }

    private long activeTokenCount(UUID familyId) {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM refresh_tokens
                WHERE family_id = ? AND revoked_at IS NULL
                """, Long.class, familyId);
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IllegalStateException(ex);
        }
    }
}
