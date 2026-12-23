package com.twiggy.genie.address.controller;

import com.twiggy.genie.address.dto.request.CreateAddressRequest;
import com.twiggy.genie.address.dto.request.UpdateAddressRequest;
import com.twiggy.genie.address.dto.response.AddressResponse;
import com.twiggy.genie.address.service.DeliveryAddressService;
import com.twiggy.genie.dto.response.ApiResponse;
import com.twiggy.genie.security.CurrentUserService;
import jakarta.validation.Valid;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me/addresses")
@RequiredArgsConstructor
public class DeliveryAddressController {

    private final DeliveryAddressService deliveryAddressService;
    private final CurrentUserService currentUserService;

    @PostMapping
    public ResponseEntity<ApiResponse<AddressResponse>> create(
            @Valid @RequestBody CreateAddressRequest request) {
        AddressResponse address = deliveryAddressService.create(
                currentUserService.requireUserId(), request);
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.success("Address created successfully", address));
    }

    @GetMapping
    public ResponseEntity<ApiResponse<List<AddressResponse>>> list() {
        return ResponseEntity.ok(ApiResponse.success(
                "Addresses retrieved successfully",
                deliveryAddressService.list(currentUserService.requireUserId())));
    }

    @GetMapping("/{id}")
    public ResponseEntity<ApiResponse<AddressResponse>> get(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                "Address retrieved successfully",
                deliveryAddressService.get(currentUserService.requireUserId(), id)));
    }

    @PutMapping("/{id}")
    public ResponseEntity<ApiResponse<AddressResponse>> update(
            @PathVariable UUID id,
            @Valid @RequestBody UpdateAddressRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "Address updated successfully",
                deliveryAddressService.update(currentUserService.requireUserId(), id, request)));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivate(@PathVariable UUID id) {
        deliveryAddressService.deactivate(currentUserService.requireUserId(), id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/default")
    public ResponseEntity<ApiResponse<AddressResponse>> setDefault(@PathVariable UUID id) {
        return ResponseEntity.ok(ApiResponse.success(
                "Default address updated successfully",
                deliveryAddressService.setDefault(currentUserService.requireUserId(), id)));
    }
}
