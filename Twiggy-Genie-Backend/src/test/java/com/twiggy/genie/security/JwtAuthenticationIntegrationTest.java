package com.twiggy.genie.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItems;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.enums.AccountStatus;
import com.twiggy.genie.enums.UserRole;
import com.twiggy.genie.repository.AppUserRepository;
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
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class JwtAuthenticationIntegrationTest {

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
    private static final String PROTECTED_URL = "/api/v1/test/protected";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private AppUserRepository appUserRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JwtEncoder jwtEncoder;
    @Autowired private JwtProperties jwtProperties;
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
    @DisplayName("A valid access token authenticates the request with ROLE_CUSTOMER")
    void validTokenAuthenticatesCustomer() throws Exception {
        AppUser user = createCustomer("jwt@example.com");
        String accessToken = loginToken("jwt@example.com", PASSWORD);

        MvcResult result = mockMvc.perform(get(PROTECTED_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(user.getId().toString()))
                .andExpect(jsonPath("$.principal").value(user.getId().toString()))
                .andExpect(jsonPath("$.authorities", hasItems("ROLE_CUSTOMER")))
                .andReturn();

        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    @DisplayName("Missing Authorization header is rejected with JSON 401")
    void missingAuthorizationHeaderReturnsUnauthorized() throws Exception {
        mockMvc.perform(get(PROTECTED_URL))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    @DisplayName("Malformed bearer token is rejected with 401")
    void invalidBearerTokenReturnsUnauthorized() throws Exception {
        protectedRequest("not-a-jwt")
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    @DisplayName("Expired JWT is rejected with 401")
    void expiredTokenReturnsUnauthorized() throws Exception {
        Instant now = Instant.now();
        String token = token(UUID.randomUUID().toString(), jwtProperties.issuer(),
                now.minus(Duration.ofHours(2)), now.minus(Duration.ofHours(1)),
                List.of(UserRole.ROLE_CUSTOMER.name()));

        protectedRequest(token).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Tampered JWT is rejected with 401")
    void tamperedTokenReturnsUnauthorized() throws Exception {
        String token = validToken(UUID.randomUUID(), List.of(UserRole.ROLE_CUSTOMER.name()));
        int signatureStart = token.lastIndexOf('.') + 1;
        char replacement = token.charAt(signatureStart) == 'A' ? 'B' : 'A';
        String tampered = token.substring(0, signatureStart)
                + replacement
                + token.substring(signatureStart + 1);

        protectedRequest(tampered).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("JWT with the wrong issuer is rejected with 401")
    void wrongIssuerReturnsUnauthorized() throws Exception {
        Instant now = Instant.now();
        String token = token(UUID.randomUUID().toString(), "unexpected-issuer",
                now, now.plusSeconds(300), List.of(UserRole.ROLE_CUSTOMER.name()));

        protectedRequest(token).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("JWT without a subject is rejected with 401")
    void missingSubjectReturnsUnauthorized() throws Exception {
        Instant now = Instant.now();
        String token = token(null, jwtProperties.issuer(),
                now, now.plusSeconds(300), List.of(UserRole.ROLE_CUSTOMER.name()));

        protectedRequest(token).andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Unsupported or wrongly typed role claims are rejected safely")
    void invalidRoleClaimReturnsUnauthorized() throws Exception {
        UUID userId = UUID.randomUUID();
        protectedRequest(validToken(userId, List.of("ROLE_SUPERADMIN")))
                .andExpect(status().isUnauthorized());
        protectedRequest(validToken(userId, "ROLE_CUSTOMER"))
                .andExpect(status().isUnauthorized());
        protectedRequest(validToken(userId, List.of()))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("ROLE_ADMIN is mapped when present in a valid token")
    void adminRoleIsMapped() throws Exception {
        String token = validToken(UUID.randomUUID(),
                List.of(UserRole.ROLE_ADMIN.name(), UserRole.ROLE_CUSTOMER.name()));

        mockMvc.perform(get(PROTECTED_URL).header(HttpHeaders.AUTHORIZATION, "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authorities", hasItems("ROLE_ADMIN", "ROLE_CUSTOMER")));
    }

    @Test
    @DisplayName("Registration endpoint remains public")
    void registrationRemainsPublic() throws Exception {
        mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson("public-register@example.com")))
                .andExpect(status().isCreated());
    }

    @Test
    @DisplayName("Login endpoint remains public")
    void loginRemainsPublic() throws Exception {
        createCustomer("public-login@example.com");

        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson("public-login@example.com", PASSWORD)))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(result.getRequest().getSession(false)).isNull();
    }

    @Test
    @DisplayName("Health endpoint remains public")
    void healthRemainsPublic() throws Exception {
        mockMvc.perform(get("/actuator/health")).andExpect(status().isOk());
    }

    @Test
    @DisplayName("Business endpoints remain protected")
    void otherEndpointsRemainProtected() throws Exception {
        mockMvc.perform(get("/api/v1/restaurants"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Security context is not retained between requests")
    void securityContextIsNotRetained() throws Exception {
        String accessToken = validToken(UUID.randomUUID(), List.of(UserRole.ROLE_CUSTOMER.name()));

        mockMvc.perform(get(PROTECTED_URL)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken))
                .andExpect(status().isOk());

        mockMvc.perform(get(PROTECTED_URL))
                .andExpect(status().isUnauthorized());
    }

    private ResultActions protectedRequest(String token) throws Exception {
        return mockMvc.perform(get(PROTECTED_URL)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + token));
    }

    private AppUser createCustomer(String email) {
        Instant now = Instant.now();
        AppUser user = new AppUser(
                UUID.randomUUID(),
                email,
                passwordEncoder.encode(PASSWORD),
                "JWT User",
                null,
                AccountStatus.ACTIVE,
                false,
                now,
                now);
        user.addRole(UserRole.ROLE_CUSTOMER);
        return appUserRepository.saveAndFlush(user);
    }

    private String loginToken(String email, String password) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(loginJson(email, password)))
                .andExpect(status().isOk())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString())
                .get("data").get("accessToken").asString();
    }

    private String validToken(UUID userId, Object roles) {
        Instant now = Instant.now();
        return token(userId.toString(), jwtProperties.issuer(),
                now, now.plusSeconds(300), roles);
    }

    private String token(String subject, String issuer, Instant issuedAt,
                         Instant expiresAt, Object roles) {
        JwtClaimsSet.Builder claims = JwtClaimsSet.builder()
                .issuer(issuer)
                .issuedAt(issuedAt)
                .expiresAt(expiresAt)
                .id(UUID.randomUUID().toString())
                .claim("roles", roles);
        if (subject != null) {
            claims.subject(subject);
        }
        return jwtEncoder.encode(JwtEncoderParameters.from(
                        JwsHeader.with(MacAlgorithm.HS256).build(), claims.build()))
                .getTokenValue();
    }

    private String loginJson(String email, String password) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("password", password);
        return objectMapper.writeValueAsString(body);
    }

    private String registrationJson(String email) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("password", PASSWORD);
        body.put("displayName", "Public User");
        body.put("phone", null);
        return objectMapper.writeValueAsString(body);
    }
}
