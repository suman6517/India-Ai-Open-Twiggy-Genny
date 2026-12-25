package com.twiggy.genie.user.service;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.UserProfile;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.exception.InvalidAllergyRequestException;
import com.twiggy.genie.exception.UserNotFoundException;
import com.twiggy.genie.exception.UserProfileNotFoundException;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.UserProfileRepository;
import com.twiggy.genie.user.dto.request.UpdateUserAllergiesRequest;
import com.twiggy.genie.user.dto.request.UpdateUserProfileRequest;
import com.twiggy.genie.user.dto.response.CurrentUserResponse;
import com.twiggy.genie.user.dto.response.UserAllergiesResponse;
import com.twiggy.genie.user.mapper.UserMapper;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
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

    public UserAllergiesResponse getCurrentUserAllergies(UUID userId) {
        AppUser user = requireUser(userId);
        return new UserAllergiesResponse(sortedAllergens(user.getAllergens()));
    }

    @Transactional
    public UserAllergiesResponse updateCurrentUserAllergies(UUID userId, UpdateUserAllergiesRequest request) {
        AppUser user = requireUser(userId);
        List<Allergen> allergens = normalizeAllergens(request.allergens());
        user.replaceAllergens(allergens);
        user.touch(Instant.now());
        return new UserAllergiesResponse(sortedAllergens(user.getAllergens()));
    }

    private static List<Allergen> normalizeAllergens(List<Allergen> allergens) {
        if (allergens == null) {
            throw new InvalidAllergyRequestException("Allergens are required");
        }
        Set<Allergen> unique = new LinkedHashSet<>();
        for (Allergen allergen : allergens) {
            if (allergen == null) {
                throw new InvalidAllergyRequestException("Allergen value must not be null");
            }
            if (!unique.add(allergen)) {
                throw new InvalidAllergyRequestException("Duplicate allergen: " + allergen.name());
            }
        }
        return new ArrayList<>(unique);
    }

    private static List<Allergen> sortedAllergens(Set<Allergen> allergens) {
        return allergens.stream()
                .sorted(Comparator.comparing(Enum::name))
                .toList();
    }

    private AppUser requireUser(UUID userId) {
        return appUserRepository.findById(userId).orElseThrow(UserNotFoundException::new);
    }

    private UserProfile requireProfile(UUID userId) {
        return userProfileRepository.findByUserId(userId).orElseThrow(UserProfileNotFoundException::new);
    }
}
