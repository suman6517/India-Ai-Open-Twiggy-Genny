package com.twiggy.genie.support;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.ObjectMapper;

/**
 * Shared setup for the new non-auth integration tests. Existing auth tests are
 * deliberately not modified.
 */
public final class IntegrationTestSupport {

    public static final String PASSWORD = "StrongPassword123!";
    public static final String TRUNCATE_ALL_SQL = """
            TRUNCATE TABLE order_item_allergens, order_status_history, order_items,
                customer_orders, cart_items, carts, dish_allergens, dishes, restaurants,
                user_allergens, user_roles, user_profiles, delivery_addresses,
                refresh_tokens, refresh_token_families, dataset_import_runs, app_users,
                checkout_group_item_allergens, checkout_group_items, payment_attempts,
                payment_webhook_events, checkout_groups, refunds
            CASCADE
            """;

    private IntegrationTestSupport() {
    }

    public record Session(UUID userId, String accessToken) {

        public String bearer() {
            return "Bearer " + accessToken;
        }
    }

    public static Session registerAndLogin(MockMvc mockMvc, ObjectMapper objectMapper,
                                           String email) throws Exception {
        Map<String, Object> registration = new LinkedHashMap<>();
        registration.put("email", email);
        registration.put("password", PASSWORD);
        registration.put("displayName", "Test User");
        registration.put("phone", null);

        MvcResult registered = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(registration)))
                .andExpect(status().isCreated())
                .andReturn();
        UUID userId = UUID.fromString(objectMapper
                .readTree(registered.getResponse().getContentAsString())
                .get("data").get("id").asString());

        Map<String, Object> login = new LinkedHashMap<>();
        login.put("email", email);
        login.put("password", PASSWORD);
        MvcResult loggedIn = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(login)))
                .andExpect(status().isOk())
                .andReturn();
        String accessToken = objectMapper
                .readTree(loggedIn.getResponse().getContentAsString())
                .get("data").get("accessToken").asString();

        return new Session(userId, accessToken);
    }
}
