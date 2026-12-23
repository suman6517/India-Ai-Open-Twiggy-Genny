package com.twiggy.genie.payment;

import com.twiggy.genie.config.RazorpayProperties;
import com.twiggy.genie.exception.RazorpayGatewayException;
import com.twiggy.genie.exception.RazorpayRefundException;
import java.math.BigDecimal;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;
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

    public RazorpayRefund createRefund(String paymentId, long amountPaise,
                                       String receipt, String reason) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("amount", amountPaise);
        body.put("receipt", receipt);
        body.put("notes", Map.of("reason", reason));
        try {
            JsonNode response = restClient.post()
                    .uri("/v1/payments/{paymentId}/refund", paymentId)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .body(JsonNode.class);
            if (response == null || !response.hasNonNull("id")) {
                throw new RazorpayRefundException(
                        "Razorpay returned an invalid refund response", true, null);
            }
            return new RazorpayRefund(
                    response.get("id").asString(),
                    response.path("payment_id").asString(paymentId),
                    response.path("amount").asLong(0),
                    response.path("currency").asString(""),
                    response.path("status").asString(""));
        } catch (RestClientResponseException ex) {
            int status = ex.getStatusCode().value();
            boolean uncertain = ex.getStatusCode().is5xxServerError()
                    || status == 408
                    || status == 429;
            throw new RazorpayRefundException("Unable to create Razorpay refund", uncertain, ex);
        } catch (ResourceAccessException ex) {
            throw new RazorpayRefundException("Razorpay refund outcome is unknown", true, ex);
        } catch (RestClientException ex) {
            throw new RazorpayRefundException("Unable to create Razorpay refund", true, ex);
        }
    }

    public record RazorpayRefund(
            String id,
            String paymentId,
            long amount,
            String currency,
            String status) {

        public boolean isProcessed() {
            return "processed".equals(status);
        }

        public boolean isFailed() {
            return "failed".equals(status);
        }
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
