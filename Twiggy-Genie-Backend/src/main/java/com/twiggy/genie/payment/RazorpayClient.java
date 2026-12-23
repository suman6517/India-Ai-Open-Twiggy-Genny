package com.twiggy.genie.payment;

import com.twiggy.genie.config.RazorpayProperties;
import com.twiggy.genie.exception.RazorpayGatewayException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import tools.jackson.databind.JsonNode;

/**
 * Minimal Razorpay REST client. Only sandbox credentials are accepted by
 * {@link RazorpayProperties}; secrets are never logged.
 */
@Component
public class RazorpayClient {

    private final RestClient restClient;

    public RazorpayClient(RazorpayProperties properties) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder()
                .baseUrl(properties.baseUrl())
                .requestFactory(requestFactory)
                .defaultHeaders(headers -> headers.setBasicAuth(
                        properties.keyId(), properties.keySecret()))
                .build();
    }

    public RazorpayOrder createOrder(long amountPaise, String currency, String receipt) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", amountPaise);
        body.put("currency", currency);
        body.put("receipt", receipt);
        try {
            JsonNode response = restClient.post()
                    .uri("/v1/orders")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null || !response.hasNonNull("id")) {
                throw new RazorpayGatewayException("Razorpay returned an invalid order response");
            }
            return new RazorpayOrder(
                    response.get("id").asString(),
                    response.path("amount").asLong(0),
                    response.path("currency").asString("INR"));
        } catch (RestClientException ex) {
            throw new RazorpayGatewayException("Unable to create Razorpay order", ex);
        }
    }

    public RazorpayPayment fetchPayment(String paymentId) {
        try {
            JsonNode response = restClient.get()
                    .uri("/v1/payments/{paymentId}", paymentId)
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null || !response.hasNonNull("id")) {
                throw new RazorpayGatewayException("Razorpay returned an invalid payment response");
            }
            return new RazorpayPayment(
                    response.get("id").asString(),
                    response.path("order_id").asString(null),
                    response.path("amount").asLong(0),
                    response.path("currency").asString(""),
                    response.path("status").asString(""));
        } catch (RestClientException ex) {
            throw new RazorpayGatewayException("Unable to fetch Razorpay payment", ex);
        }
    }

    public record RazorpayOrder(String id, long amount, String currency) {
    }

    public record RazorpayPayment(
            String id,
            String orderId,
            long amount,
            String currency,
            String status) {

        public boolean isCaptured() {
            return "captured".equals(status);
        }

        public BigDecimal amountInRupees() {
            return BigDecimal.valueOf(amount).movePointLeft(2);
        }
    }
}
