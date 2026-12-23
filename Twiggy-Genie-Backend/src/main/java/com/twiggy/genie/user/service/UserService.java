package com.twiggy.genie.user.service;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.UserProfile;
import com.twiggy.genie.exception.UserNotFoundException;
import com.twiggy.genie.exception.UserProfileNotFoundException;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.UserProfileRepository;
import com.twiggy.genie.user.dto.request.UpdateUserProfileRequest;
import com.twiggy.genie.user.dto.response.CurrentUserResponse;
import com.twiggy.genie.user.mapper.UserMapper;
import java.time.Instant;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserService {

    private final AppUserRepository appUserRepository;
    private final UserProfileRepository userProfileRepository;
    private final UserMapper userMapper;

    public CurrentUserResponse getCurrentUser(UUID userId) {
        AppUser user = requireUser(userId);
        UserProfile profile = requireProfile(userId);
        return userMapper.toResponse(user, profile);
    }

    @Transactional
    public CurrentUserResponse updateCurrentUser(UUID userId, UpdateUserProfileRequest request) {
        AppUser user = requireUser(userId);
        UserProfile profile = requireProfile(userId);
        profile.updatePreferences(
                request.dietType(),
                request.city(),
                request.budgetLimit(),
                request.confirmationThreshold(),
                Instant.now());
        return userMapper.toResponse(user, profile);
    }

    private AppUser requireUser(UUID userId) {
        return appUserRepository.findById(userId).orElseThrow(UserNotFoundException::new);
    }

    private UserProfile requireProfile(UUID userId) {
        return userProfileRepository.findByUserId(userId).orElseThrow(UserProfileNotFoundException::new);
    }
}
