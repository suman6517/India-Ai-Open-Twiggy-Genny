package com.twiggy.genie.payment;

import com.twiggy.genie.dto.response.ApiResponse;
import com.twiggy.genie.payment.dto.request.CreatePaymentRequest;
import com.twiggy.genie.payment.dto.request.VerifyPaymentRequest;
import com.twiggy.genie.payment.dto.response.PaymentDetailsResponse;
import com.twiggy.genie.payment.dto.response.PaymentOrderResponse;
import com.twiggy.genie.payment.dto.response.PaymentVerificationResponse;
import com.twiggy.genie.security.CurrentUserService;
import jakarta.validation.Valid;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/payments")
@RequiredArgsConstructor
public class PaymentController {

    private final PaymentService paymentService;
    private final PaymentWebhookService paymentWebhookService;
    private final CurrentUserService currentUserService;

    @PostMapping("/create")
    public ResponseEntity<ApiResponse<PaymentOrderResponse>> create(
            @Valid @RequestBody CreatePaymentRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Payment order created successfully",
                paymentService.createPayment(
                        currentUserService.requireUserId(), request.checkoutId())));
    }

    @PostMapping("/verify")
    public ResponseEntity<ApiResponse<PaymentVerificationResponse>> verify(
            @Valid @RequestBody VerifyPaymentRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Payment verified successfully",
                paymentService.verifyPayment(
                        currentUserService.requireUserId(), request)));
    }

    @GetMapping("/{paymentId}")
    public ResponseEntity<ApiResponse<PaymentDetailsResponse>> details(
            @PathVariable UUID paymentId) {
        return ResponseEntity.ok(ApiResponse.success(
                "Payment retrieved successfully",
                paymentService.getPayment(currentUserService.requireUserId(), paymentId)));
    }

    @PostMapping("/webhook")
    public ResponseEntity<ApiResponse<Void>> webhook(
            @RequestBody byte[] rawBody,
            @RequestHeader(value = "X-Razorpay-Signature", required = false) String signature,
            @RequestHeader(value = "X-Razorpay-Event-Id", required = false) String eventId) {
        paymentWebhookService.handle(rawBody, signature, eventId);
        return ResponseEntity.ok(ApiResponse.success("Webhook processed successfully", null));
    }
}
