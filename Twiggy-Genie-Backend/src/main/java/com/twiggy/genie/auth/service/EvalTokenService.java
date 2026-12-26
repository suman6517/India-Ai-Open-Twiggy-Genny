package com.twiggy.genie.auth.service;

import com.twiggy.genie.auth.dto.EvalTokenRequest;
import com.twiggy.genie.auth.dto.EvalTokenResponse;
import com.twiggy.genie.auth.dto.EvalSessionResponse;
import com.twiggy.genie.auth.service.RefreshTokenService;
import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.UserProfile;
import com.twiggy.genie.enums.AccountStatus;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.DietType;
import com.twiggy.genie.enums.UserRole;
import com.twiggy.genie.exception.InvalidRegistrationException;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.UserProfileRepository;
import com.twiggy.genie.security.JwtService;
import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class EvalTokenService {

    static final BigDecimal DEFAULT_CONFIRMATION_THRESHOLD = new BigDecimal("2000.00");
    private static final SecureRandom RANDOM = new SecureRandom();

    private final AppUserRepository appUserRepository;
    private final UserProfileRepository userProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;

    @Transactional
    public EvalTokenResponse issue(EvalTokenRequest request) {
        AppUser user = createEvalUser(request);
        JwtService.IssuedAccessToken accessToken = jwtService.issueAccessToken(user);
        return new EvalTokenResponse(accessToken.token());
    }

    /**
     * Creates a fresh evaluation user/profile and issues a refreshable token pair.
     * Reuses the same JWT and refresh-token services as normal customer auth.
     */
    @Transactional
    public EvalSessionResponse issueSession(EvalTokenRequest request) {
        AppUser user = createEvalUser(request);
        JwtService.IssuedAccessToken accessToken = jwtService.issueAccessToken(user);
        RefreshTokenService.IssuedRefreshToken refreshToken =
                refreshTokenService.issueForNewSession(user);
        return new EvalSessionResponse(
                accessToken.token(),
                refreshToken.token(),
                "Bearer",
                accessToken.expiresInSeconds());
    }

    private AppUser createEvalUser(EvalTokenRequest request) {
        DietType dietType = parseDiet(request.diet());
        Instant now = Instant.now();
        UUID userId = UUID.randomUUID();

        String email = "eval-" + userId + "@eval.twiggy.local";
        String rawPassword = randomPassword();
        AppUser user = new AppUser(
                userId,
                email,
                passwordEncoder.encode(rawPassword),
                "Eval User",
                null,
                AccountStatus.ACTIVE,
                false,
                now,
                now);
        user.addRole(UserRole.ROLE_CUSTOMER);
        for (String allergenValue : request.allergens()) {
            user.addAllergen(parseAllergen(allergenValue));
        }
        appUserRepository.saveAndFlush(user);

        userProfileRepository.save(new UserProfile(
                user,
                dietType,
                request.city(),
                request.budget(),
                DEFAULT_CONFIRMATION_THRESHOLD,
                now,
                now));
        return user;
    }

    private static DietType parseDiet(String value) {
        if (value == null || value.isBlank()) {
            throw new InvalidRegistrationException("Diet is required");
        }
        String normalized = value.trim().toLowerCase(Locale.ROOT);
        return switch (normalized) {
            case "veg" -> DietType.VEG;
            case "jain" -> DietType.JAIN;
            case "eggetarian" -> DietType.EGG;
            case "nonveg" -> DietType.NONVEG;
            default -> throw new InvalidRegistrationException(
                    "Diet must be one of: veg, jain, eggetarian, nonveg");
        };
    }

    private static Allergen parseAllergen(String value) {
        if (value == null || value.isBlank()) {
            throw new InvalidRegistrationException("Allergen must not be blank");
        }
        try {
            return Allergen.valueOf(value.trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            throw new InvalidRegistrationException("Unsupported allergen: " + value.trim());
        }
    }

    private static String randomPassword() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
