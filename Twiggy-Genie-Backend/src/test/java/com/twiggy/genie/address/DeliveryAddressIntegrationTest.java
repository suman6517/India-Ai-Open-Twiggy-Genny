package com.twiggy.genie.address;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.twiggy.genie.address.dto.request.CreateAddressRequest;
import com.twiggy.genie.address.dto.response.AddressResponse;
import com.twiggy.genie.address.service.DeliveryAddressService;
import com.twiggy.genie.entity.DeliveryAddress;
import com.twiggy.genie.repository.DeliveryAddressRepository;
import com.twiggy.genie.support.IntegrationTestSupport;
import com.twiggy.genie.support.IntegrationTestSupport.Session;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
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
class DeliveryAddressIntegrationTest {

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

    private static final String ADDRESSES_URL = "/api/v1/users/me/addresses";

    @Autowired private MockMvc mockMvc;
    @Autowired private ObjectMapper objectMapper;
    @Autowired private JdbcTemplate jdbcTemplate;
    @Autowired private DeliveryAddressService deliveryAddressService;

    @MockitoSpyBean private DeliveryAddressRepository deliveryAddressRepository;

    private Session session;

    @BeforeEach
    void setUp() throws Exception {
        jdbcTemplate.execute(IntegrationTestSupport.TRUNCATE_ALL_SQL);
        session = IntegrationTestSupport.registerAndLogin(
                mockMvc, objectMapper, "address@example.com");
    }

    @Test
    @DisplayName("Creates, lists and retrieves own addresses; first address becomes default")
    void createsListsAndGetsAddresses() throws Exception {
        JsonNode first = createAddress(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 12.971599, 77.594566, false));
        JsonNode second = createAddress(addressJson("WORK", "2 Office Road", "Bengaluru",
                "560002", 12.972000, 77.595000, false));

        assertThat(first.get("isDefault").asBoolean()).isTrue();
        assertThat(second.get("isDefault").asBoolean()).isFalse();
        assertThat(first.get("label").asString()).isEqualTo("HOME");
        assertThat(first.get("lat").decimalValue()).isEqualByComparingTo("12.971599");

        mockMvc.perform(get(ADDRESSES_URL)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].id").value(first.get("id").asString()))
                .andExpect(jsonPath("$.data[0].isDefault").value(true));

        mockMvc.perform(get(ADDRESSES_URL + "/" + first.get("id").asString())
                        .header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.line1").value("1 Main Road"))
                .andExpect(jsonPath("$.data.city").value("Bengaluru"))
                .andExpect(jsonPath("$.data.postalCode").value("560001"));
    }

    @Test
    @DisplayName("Creating an explicit default clears the previous default")
    void creatingExplicitDefaultClearsPrevious() throws Exception {
        JsonNode first = createAddress(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 12.971599, 77.594566, false));
        JsonNode second = createAddress(addressJson("WORK", "2 Office Road", "Bengaluru",
                "560002", 12.972000, 77.595000, true));

        assertThat(second.get("isDefault").asBoolean()).isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT is_default FROM delivery_addresses WHERE id = ?",
                Boolean.class, UUID.fromString(first.get("id").asString()))).isFalse();
        assertThat(activeDefaultCount(session.userId())).isEqualTo(1);
    }

    @Test
    @DisplayName("Updates address details without changing default status")
    void updatesAddress() throws Exception {
        JsonNode created = createAddress(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 12.971599, 77.594566, false));
        String id = created.get("id").asString();

        mockMvc.perform(put(ADDRESSES_URL + "/" + id)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressJson("WORK", "9 New Road", "Mumbai",
                                "400001", 19.076000, 72.877700, null)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.label").value("WORK"))
                .andExpect(jsonPath("$.data.line1").value("9 New Road"))
                .andExpect(jsonPath("$.data.city").value("Mumbai"))
                .andExpect(jsonPath("$.data.postalCode").value("400001"))
                .andExpect(jsonPath("$.data.isDefault").value(true));

        mockMvc.perform(get(ADDRESSES_URL + "/" + id)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.city").value("Mumbai"));
    }

    @Test
    @DisplayName("Switching the default keeps exactly one active default")
    void switchesDefault() throws Exception {
        JsonNode first = createAddress(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 12.971599, 77.594566, false));
        JsonNode second = createAddress(addressJson("WORK", "2 Office Road", "Bengaluru",
                "560002", 12.972000, 77.595000, false));
        String firstId = first.get("id").asString();
        String secondId = second.get("id").asString();

        setDefault(secondId).andExpect(status().isOk())
                .andExpect(jsonPath("$.data.isDefault").value(true));
        assertThat(activeDefaultCount(session.userId())).isEqualTo(1);
        assertThat(defaultAddressId(session.userId())).isEqualTo(UUID.fromString(secondId));

        setDefault(firstId).andExpect(status().isOk());
        assertThat(activeDefaultCount(session.userId())).isEqualTo(1);
        assertThat(defaultAddressId(session.userId())).isEqualTo(UUID.fromString(firstId));

        // Idempotent when the address is already the default.
        setDefault(firstId).andExpect(status().isOk());
        assertThat(activeDefaultCount(session.userId())).isEqualTo(1);
    }

    @Test
    @DisplayName("Deleting the default promotes the oldest remaining address")
    void deactivatesAddress() throws Exception {
        JsonNode first = createAddress(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 12.971599, 77.594566, false));
        JsonNode second = createAddress(addressJson("WORK", "2 Office Road", "Bengaluru",
                "560002", 12.972000, 77.595000, false));
        String firstId = first.get("id").asString();
        UUID secondId = UUID.fromString(second.get("id").asString());

        mockMvc.perform(delete(ADDRESSES_URL + "/" + firstId)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isNoContent());

        mockMvc.perform(get(ADDRESSES_URL)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(secondId.toString()))
                .andExpect(jsonPath("$.data[0].isDefault").value(true));
        mockMvc.perform(get(ADDRESSES_URL + "/" + firstId)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isNotFound());

        Map<String, Object> row = jdbcTemplate.queryForMap(
                "SELECT is_active, is_default FROM delivery_addresses WHERE id = ?",
                UUID.fromString(firstId));
        assertThat(row.get("is_active")).isEqualTo(false);
        assertThat(row.get("is_default")).isEqualTo(false);
        assertThat(activeDefaultCount(session.userId())).isEqualTo(1);
        assertThat(defaultAddressId(session.userId())).isEqualTo(secondId);
    }

    @Test
    @DisplayName("Rejects invalid coordinates, postal codes, labels and required fields")
    void invalidAddressPayloads() throws Exception {
        expectBadRequest(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 91, 77.594566, false));
        expectBadRequest(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", -91, 77.594566, false));
        expectBadRequest(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 12.971599, 181, false));
        expectBadRequest(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 12.971599, -181, false));
        expectBadRequest(addressJson("HOME", "1 Main Road", "Bengaluru",
                "ABC123", 12.971599, 77.594566, false));
        expectBadRequest(addressJson("CAFE", "1 Main Road", "Bengaluru",
                "560001", 12.971599, 77.594566, false));
        expectBadRequest(addressJson("HOME", null, "Bengaluru",
                "560001", 12.971599, 77.594566, false));
        expectBadRequest(addressJson("HOME", "1 Main Road", null,
                "560001", 12.971599, 77.594566, false));
        expectBadRequest(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 12.971599, null, false));

        JsonNode existing = createAddress(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 12.971599, 77.594566, false));
        String existingId = existing.get("id").asString();
        mockMvc.perform(put(ADDRESSES_URL + "/" + existingId)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressJson("HOME", "1 Main Road", "Bengaluru",
                                "560001", 91, 77.594566, null)))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put(ADDRESSES_URL + "/" + existingId)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressJson("HOME", "1 Main Road", "Bengaluru",
                                "ABC123", 12.971599, 77.594566, null)))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get(ADDRESSES_URL + "/not-a-uuid")
                        .header(HttpHeaders.AUTHORIZATION, session.bearer()))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("Unsupported content type returns 415")
    void unsupportedContentTypeReturns415() throws Exception {
        mockMvc.perform(post(ADDRESSES_URL)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("not json"))
                .andExpect(status().isUnsupportedMediaType());
    }

    @Test
    @DisplayName("A customer cannot read or mutate another customer's address")
    void crossUserAccessReturnsNotFound() throws Exception {
        JsonNode address = createAddress(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 12.971599, 77.594566, false));
        String id = address.get("id").asString();
        Session other = IntegrationTestSupport.registerAndLogin(
                mockMvc, objectMapper, "other-address@example.com");

        mockMvc.perform(get(ADDRESSES_URL + "/" + id)
                        .header(HttpHeaders.AUTHORIZATION, other.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(put(ADDRESSES_URL + "/" + id)
                        .header(HttpHeaders.AUTHORIZATION, other.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressJson("WORK", "Hacked", "Delhi",
                                "110001", 28.61, 77.20, null)))
                .andExpect(status().isNotFound());
        mockMvc.perform(delete(ADDRESSES_URL + "/" + id)
                        .header(HttpHeaders.AUTHORIZATION, other.bearer()))
                .andExpect(status().isNotFound());
        mockMvc.perform(patch(ADDRESSES_URL + "/" + id + "/default")
                        .header(HttpHeaders.AUTHORIZATION, other.bearer()))
                .andExpect(status().isNotFound());

        mockMvc.perform(get(ADDRESSES_URL)
                        .header(HttpHeaders.AUTHORIZATION, other.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(0));
        assertThat(jdbcTemplate.queryForObject(
                "SELECT line1 FROM delivery_addresses WHERE id = ?",
                String.class, UUID.fromString(id))).isEqualTo("1 Main Road");
    }

    @Test
    @DisplayName("Address endpoints require authentication")
    void unauthenticatedRequestsReturnUnauthorized() throws Exception {
        UUID id = UUID.randomUUID();
        mockMvc.perform(post(ADDRESSES_URL)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressJson("HOME", "1 Main Road", "Bengaluru",
                                "560001", 12.971599, 77.594566, false)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(get(ADDRESSES_URL)).andExpect(status().isUnauthorized());
        mockMvc.perform(get(ADDRESSES_URL + "/" + id)).andExpect(status().isUnauthorized());
        mockMvc.perform(put(ADDRESSES_URL + "/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressJson("WORK", "2 Office Road", "Bengaluru",
                                "560002", 12.972000, 77.595000, null)))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(delete(ADDRESSES_URL + "/" + id)).andExpect(status().isUnauthorized());
        mockMvc.perform(patch(ADDRESSES_URL + "/" + id + "/default"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("Concurrent default changes leave exactly one active default")
    void concurrentDefaultChangesRemainUnique() throws Exception {
        JsonNode first = createAddress(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 12.971599, 77.594566, false));
        JsonNode second = createAddress(addressJson("WORK", "2 Office Road", "Bengaluru",
                "560002", 12.972000, 77.595000, false));
        UUID firstId = UUID.fromString(first.get("id").asString());
        UUID secondId = UUID.fromString(second.get("id").asString());

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<AddressResponse> firstAttempt = () -> {
            start.await();
            return deliveryAddressService.setDefault(session.userId(), firstId);
        };
        Callable<AddressResponse> secondAttempt = () -> {
            start.await();
            return deliveryAddressService.setDefault(session.userId(), secondId);
        };
        try {
            Future<AddressResponse> firstFuture = executor.submit(firstAttempt);
            Future<AddressResponse> secondFuture = executor.submit(secondAttempt);
            start.countDown();
            firstFuture.get(30, TimeUnit.SECONDS);
            secondFuture.get(30, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(activeDefaultCount(session.userId())).isEqualTo(1);
        assertThat(defaultAddressId(session.userId())).isIn(firstId, secondId);
    }

    @Test
    @DisplayName("Concurrent creates serialize on the user row and both succeed")
    void concurrentCreatesSerialize() throws Exception {
        createAddress(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 12.971599, 77.594566, false));

        ExecutorService executor = Executors.newFixedThreadPool(2);
        CountDownLatch start = new CountDownLatch(1);
        Callable<AddressResponse> firstAttempt = () -> {
            start.await();
            return deliveryAddressService.create(
                    session.userId(), createRequest("Concurrent A", true));
        };
        Callable<AddressResponse> secondAttempt = () -> {
            start.await();
            return deliveryAddressService.create(
                    session.userId(), createRequest("Concurrent B", true));
        };
        try {
            Future<AddressResponse> firstFuture = executor.submit(firstAttempt);
            Future<AddressResponse> secondFuture = executor.submit(secondAttempt);
            start.countDown();
            firstFuture.get(30, TimeUnit.SECONDS);
            secondFuture.get(30, TimeUnit.SECONDS);
        } finally {
            executor.shutdownNow();
        }

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM delivery_addresses", Long.class)).isEqualTo(3);
        assertThat(activeDefaultCount(session.userId())).isEqualTo(1);
    }

    @Test
    @DisplayName("A failed address save rolls back the previous default change")
    void failedSaveRollsBackDefaultChange() throws Exception {
        JsonNode first = createAddress(addressJson("HOME", "1 Main Road", "Bengaluru",
                "560001", 12.971599, 77.594566, false));
        UUID firstId = UUID.fromString(first.get("id").asString());
        doThrow(new DataIntegrityViolationException("forced failure"))
                .when(deliveryAddressRepository).saveAndFlush(any(DeliveryAddress.class));

        mockMvc.perform(post(ADDRESSES_URL)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(addressJson("WORK", "2 Office Road", "Bengaluru",
                                "560002", 12.972000, 77.595000, true)))
                .andExpect(status().isConflict());

        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM delivery_addresses", Long.class)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT is_default FROM delivery_addresses WHERE id = ?",
                Boolean.class, firstId)).isTrue();
    }

    private org.springframework.test.web.servlet.ResultActions setDefault(String id) throws Exception {
        return mockMvc.perform(patch(ADDRESSES_URL + "/" + id + "/default")
                .header(HttpHeaders.AUTHORIZATION, session.bearer()));
    }

    private JsonNode createAddress(String json) throws Exception {
        MvcResult result = mockMvc.perform(post(ADDRESSES_URL)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isCreated())
                .andReturn();
        return objectMapper.readTree(result.getResponse().getContentAsString()).get("data");
    }

    private void expectBadRequest(String json) throws Exception {
        mockMvc.perform(post(ADDRESSES_URL)
                        .header(HttpHeaders.AUTHORIZATION, session.bearer())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    private long activeDefaultCount(UUID userId) {
        return jdbcTemplate.queryForObject("""
                SELECT COUNT(*) FROM delivery_addresses
                WHERE user_id = ? AND is_default = true AND is_active = true
                """, Long.class, userId);
    }

    private UUID defaultAddressId(UUID userId) {
        return jdbcTemplate.queryForObject("""
                SELECT id FROM delivery_addresses
                WHERE user_id = ? AND is_default = true AND is_active = true
                """, UUID.class, userId);
    }

    private CreateAddressRequest createRequest(String line1, boolean isDefault) {
        return new CreateAddressRequest(
                "HOME", line1, null, "Bengaluru", "Karnataka", "560001",
                new BigDecimal("12.971599"), new BigDecimal("77.594566"),
                "+919876543210", isDefault);
    }

    private String addressJson(String label, String line1, String city, String postalCode,
                               Object lat, Object lng, Boolean isDefault) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("label", label);
        body.put("line1", line1);
        body.put("line2", null);
        body.put("city", city);
        body.put("state", "Karnataka");
        body.put("postalCode", postalCode);
        body.put("lat", lat);
        body.put("lng", lng);
        body.put("contactPhone", "+919876543210");
        if (isDefault != null) {
            body.put("isDefault", isDefault);
        }
        return objectMapper.writeValueAsString(body);
    }
}
