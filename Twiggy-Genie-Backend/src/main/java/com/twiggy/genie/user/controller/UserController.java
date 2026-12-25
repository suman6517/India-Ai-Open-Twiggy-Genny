package com.twiggy.genie.user.controller;

import com.twiggy.genie.dto.response.ApiResponse;
import com.twiggy.genie.security.CurrentUserService;
import com.twiggy.genie.user.dto.request.UpdateUserAllergiesRequest;
import com.twiggy.genie.user.dto.request.UpdateUserProfileRequest;
import com.twiggy.genie.user.dto.response.CurrentUserResponse;
import com.twiggy.genie.user.dto.response.UserAllergiesResponse;
import com.twiggy.genie.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users/me")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final CurrentUserService currentUserService;

    @GetMapping
    public ResponseEntity<ApiResponse<CurrentUserResponse>> getCurrentUser() {
        return ResponseEntity.ok(ApiResponse.success(
                "User profile retrieved successfully",
                userService.getCurrentUser(currentUserService.requireUserId())));
    }

    @PutMapping
    public ResponseEntity<ApiResponse<CurrentUserResponse>> updateCurrentUser(
            @Valid @RequestBody UpdateUserProfileRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "User profile updated successfully",
                userService.updateCurrentUser(currentUserService.requireUserId(), request)));
    }

    @GetMapping("/allergies")
    public ResponseEntity<ApiResponse<UserAllergiesResponse>> getCurrentUserAllergies() {
        return ResponseEntity.ok(ApiResponse.success(
                "User allergies retrieved successfully",
                userService.getCurrentUserAllergies(currentUserService.requireUserId())));
    }

    @PutMapping("/allergies")
    public ResponseEntity<ApiResponse<UserAllergiesResponse>> updateCurrentUserAllergies(
            @Valid @RequestBody UpdateUserAllergiesRequest request) {
        return ResponseEntity.ok(ApiResponse.success(
                "User allergies updated successfully",
                userService.updateCurrentUserAllergies(currentUserService.requireUserId(), request)));
    }
}
