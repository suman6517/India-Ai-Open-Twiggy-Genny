package com.twiggy.genie.auth.controller;

import com.twiggy.genie.auth.dto.LoginRequest;
import com.twiggy.genie.auth.dto.LoginResponse;
import com.twiggy.genie.auth.dto.LogoutRequest;
import com.twiggy.genie.auth.dto.RefreshRequest;
import com.twiggy.genie.auth.dto.RefreshResponse;
import com.twiggy.genie.auth.dto.RegisterRequest;
import com.twiggy.genie.auth.dto.RegistrationResponse;
import com.twiggy.genie.auth.service.AuthService;
import com.twiggy.genie.auth.service.RefreshTokenService;
import com.twiggy.genie.dto.response.ApiResponse;
import com.twiggy.genie.exception.RefreshTokenReuseException;
import com.twiggy.genie.security.CurrentUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final RefreshTokenService refreshTokenService;
    private final CurrentUserService currentUserService;

    @PostMapping("/register")
    public ResponseEntity<ApiResponse<RegistrationResponse>> register(
            @Valid @RequestBody RegisterRequest request) {
        RegistrationResponse registration = authService.register(request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Registration successful", registration));
    }

    @PostMapping("/login")
    public ResponseEntity<ApiResponse<LoginResponse>> login(
            @Valid @RequestBody LoginRequest request) {
        LoginResponse login = authService.login(request);
        return ResponseEntity.ok(ApiResponse.success("Login successful", login));
    }

    @PostMapping("/refresh")
    public ResponseEntity<ApiResponse<RefreshResponse>> refresh(
            @Valid @RequestBody RefreshRequest request) {
        RefreshTokenService.RefreshOutcome outcome =
                refreshTokenService.rotate(request.refreshToken());
        if (outcome instanceof RefreshTokenService.RefreshOutcome.ReuseDetected) {
            // Reuse-triggered family revocation has already committed.
            throw new RefreshTokenReuseException();
        }
        RefreshResponse response =
                ((RefreshTokenService.RefreshOutcome.Success) outcome).response();
        return ResponseEntity.ok(ApiResponse.success("Token refreshed successfully", response));
    }

    @PostMapping("/logout")
    public ResponseEntity<ApiResponse<Void>> logout(@Valid @RequestBody LogoutRequest request) {
        refreshTokenService.logout(request.refreshToken(), currentUserService.requireUserId());
        return ResponseEntity.ok(ApiResponse.success("Logout successful", null));
    }
}
