package com.twiggy.genie.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.UserProfile;
import com.twiggy.genie.enums.AccountStatus;
import com.twiggy.genie.enums.UserRole;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.UserProfileRepository;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.ObjectMapper;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Testcontainers
class AuthRegistrationIntegrationTest {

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

    private static final String REGISTER_URL = "/api/v1/auth/register";
    private static final String VALID_PASSWORD = "StrongPassword123!";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @MockitoSpyBean private AppUserRepository appUserRepository;
    @Autowired private PasswordEncoder passwordEncoder;
    @Autowired private JdbcTemplate jdbcTemplate;

    @MockitoSpyBean private UserProfileRepository userProfileRepository;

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
    @DisplayName("Registration creates a CUSTOMER with a BCrypt hash, normalized email and profile")
    void registersCustomerWithHashedPasswordAndProfile() throws Exception {
        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson("  Customer@Example.COM  ", VALID_PASSWORD,
                                " John Doe ", "+919876543210")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.message").value("Registration successful"))
                .andExpect(jsonPath("$.data.id").isNotEmpty())
                .andExpect(jsonPath("$.data.email").value("customer@example.com"))
                .andExpect(jsonPath("$.data.displayName").value("John Doe"))
                .andExpect(jsonPath("$.data.role").value("ROLE_CUSTOMER"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"))
                .andExpect(jsonPath("$.data.password").doesNotExist())
                .andExpect(jsonPath("$.data.passwordHash").doesNotExist());

        AppUser user = appUserRepository.findByEmail("customer@example.com").orElseThrow();
        assertThat(user.getDisplayName()).isEqualTo("John Doe");
        assertThat(user.getPhone()).isEqualTo("+919876543210");
        assertThat(user.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT email_verified FROM app_users WHERE id = ?", Boolean.class, user.getId()))
                .isFalse();
        assertThat(jdbcTemplate.queryForList(
                "SELECT role FROM user_roles WHERE user_id = ?", String.class, user.getId()))
                .containsExactly(UserRole.ROLE_CUSTOMER.name());

        String storedHash = jdbcTemplate.queryForObject(
                "SELECT password_hash FROM app_users WHERE id = ?", String.class, user.getId());
        assertThat(storedHash)
                .isNotEqualTo(VALID_PASSWORD)
                .startsWith("$2");
        assertThat(passwordEncoder.matches(VALID_PASSWORD, storedHash)).isTrue();
        assertThat(user.verifyPassword(VALID_PASSWORD, passwordEncoder)).isTrue();
        assertThat(user.verifyPassword("WrongPassword123!", passwordEncoder)).isFalse();

        UserProfile profile = userProfileRepository.findByUserId(user.getId()).orElseThrow();
        assertThat(profile.getUserId()).isEqualTo(user.getId());
        assertThat(profile.getDietType()).isNull();
        assertThat(profile.getCity()).isNull();
        assertThat(profile.getBudgetLimit()).isNull();
        assertThat(profile.getConfirmationThreshold()).isEqualByComparingTo("2000.00");
    }

    @Test
    @DisplayName("Duplicate email, including different casing, returns 409 and creates no second user")
    void duplicateEmailReturnsConflict() throws Exception {
        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson("dup@example.com", VALID_PASSWORD, "First User", null)))
                .andExpect(status().isCreated());

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson(" DUP@Example.com ", VALID_PASSWORD, "Second User", null)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("An account with this email already exists"));

        assertThat(appUserRepository.count()).isEqualTo(1);
        assertThat(userProfileRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Registration with a new phone number succeeds")
    void registerWithNewPhoneSucceeds() throws Exception {
        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson("newphone@example.com", VALID_PASSWORD, "Phone User", "+919999999999")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.email").value("newphone@example.com"));

        AppUser user = appUserRepository.findByEmail("newphone@example.com").orElseThrow();
        assertThat(user.getPhone()).isEqualTo("+919999999999");
    }

    @Test
    @DisplayName("Duplicate phone number returns 409 with safe message and creates no second user")
    void duplicatePhoneReturnsConflict() throws Exception {
        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson("phone1@example.com", VALID_PASSWORD, "First User", "+919876543210")))
                .andExpect(status().isCreated());

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson("phone2@example.com", VALID_PASSWORD, "Second User", "+919876543210")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("This phone number is already registered."));

        assertThat(appUserRepository.count()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM app_users WHERE phone = ?", Long.class, "+919876543210"))
                .isEqualTo(1);
    }

    @Test
    @DisplayName("Concurrent/race duplicate phone is mapped safely by DB unique constraint")
    void duplicatePhoneRaceReturnsConflict() throws Exception {
        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson("race1@example.com", VALID_PASSWORD, "First User", "+918888888888")))
                .andExpect(status().isCreated());

        // Force precheck miss to exercise DB unique-index handling path.
        org.mockito.Mockito.doReturn(false).when(appUserRepository).existsByPhone("+918888888888");

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson("race2@example.com", VALID_PASSWORD, "Second User", "+918888888888")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("This phone number is already registered."));

        assertThat(appUserRepository.count()).isEqualTo(1);
    }

    @Test
    @DisplayName("Unrelated database conflict does not become duplicate-phone error")
    void unrelatedDataIntegrityConflictIsNotMappedAsDuplicatePhone() throws Exception {
        doThrow(new DataIntegrityViolationException("forced unrelated constraint",
                new RuntimeException("violates unique constraint \"some_other_constraint\"")))
                .when(userProfileRepository).save(any(UserProfile.class));

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson("unrelated@example.com", VALID_PASSWORD, "User", "+917777777777")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message")
                        .value("The request conflicts with existing data"));
    }

    @Test
    @DisplayName("Missing email returns 400 with a field error")
    void missingEmailReturnsBadRequest() throws Exception {
        expectValidationError(registrationJson(null, VALID_PASSWORD, "John Doe", null), "email");
    }

    @Test
    @DisplayName("Invalid email returns 400 with a field error")
    void invalidEmailReturnsBadRequest() throws Exception {
        expectValidationError(registrationJson("not-an-email", VALID_PASSWORD, "John Doe", null), "email");
    }

    @Test
    @DisplayName("Missing password returns 400 with a field error")
    void missingPasswordReturnsBadRequest() throws Exception {
        expectValidationError(registrationJson("user@example.com", null, "John Doe", null), "password");
    }

    @Test
    @DisplayName("Weak password returns 400 with a field error")
    void weakPasswordReturnsBadRequest() throws Exception {
        expectValidationError(registrationJson("user@example.com", "password", "John Doe", null), "password");
    }

    @Test
    @DisplayName("Missing display name returns 400 with a field error")
    void missingDisplayNameReturnsBadRequest() throws Exception {
        expectValidationError(registrationJson("user@example.com", VALID_PASSWORD, null, null), "displayName");
    }

    @Test
    @DisplayName("Public registration ignores attempted role, status and verification escalation")
    void publicRegistrationCannotAssignAdmin() throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", "role@example.com");
        body.put("password", VALID_PASSWORD);
        body.put("displayName", "Role Test");
        body.put("phone", null);
        body.put("role", "ROLE_ADMIN");
        body.put("status", "DISABLED");
        body.put("emailVerified", true);

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data.role").value("ROLE_CUSTOMER"))
                .andExpect(jsonPath("$.data.status").value("ACTIVE"));

        AppUser user = appUserRepository.findByEmail("role@example.com").orElseThrow();
        assertThat(jdbcTemplate.queryForList(
                "SELECT role FROM user_roles WHERE user_id = ?", String.class, user.getId()))
                .containsExactly(UserRole.ROLE_CUSTOMER.name());
        assertThat(user.getStatus()).isEqualTo(AccountStatus.ACTIVE);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT email_verified FROM app_users WHERE id = ?", Boolean.class, user.getId()))
                .isFalse();
    }

    @Test
    @DisplayName("Protected business endpoints remain protected")
    void protectedEndpointsRequireAuthentication() throws Exception {
        mockMvc.perform(get("/api/v1/restaurants"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Authentication required"));
    }

    @Test
    @DisplayName("Health endpoint remains public")
    void healthEndpointIsPublic() throws Exception {
        mockMvc.perform(get("/actuator/health"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("User creation rolls back when profile persistence fails")
    void registrationRollsBackWhenProfilePersistenceFails() throws Exception {
        doThrow(new DataIntegrityViolationException("forced profile failure"))
                .when(userProfileRepository).save(any(UserProfile.class));

        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(registrationJson("rollback@example.com", VALID_PASSWORD,
                                "Rollback User", null)))
                .andExpect(status().isConflict());

        assertThat(appUserRepository.findByEmail("rollback@example.com")).isEmpty();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM app_users WHERE email = ?", Long.class, "rollback@example.com"))
                .isZero();
    }

    private void expectValidationError(String json, String field) throws Exception {
        mockMvc.perform(post(REGISTER_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.errors." + field).exists());
        assertThat(appUserRepository.count()).isZero();
    }

    private String registrationJson(String email, String password, String displayName, String phone) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("email", email);
        body.put("password", password);
        body.put("displayName", displayName);
        body.put("phone", phone);
        return objectMapper.writeValueAsString(body);
    }
}
