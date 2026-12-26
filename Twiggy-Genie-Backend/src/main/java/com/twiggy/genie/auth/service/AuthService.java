package com.twiggy.genie.auth.service;

import com.twiggy.genie.auth.dto.LoginRequest;
import com.twiggy.genie.auth.dto.LoginResponse;
import com.twiggy.genie.auth.dto.RegisterRequest;
import com.twiggy.genie.auth.dto.RegistrationResponse;
import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.UserProfile;
import com.twiggy.genie.enums.AccountStatus;
import com.twiggy.genie.enums.UserRole;
import com.twiggy.genie.exception.AccountUnavailableException;
import com.twiggy.genie.exception.DuplicateEmailException;
import com.twiggy.genie.exception.DuplicatePhoneException;
import com.twiggy.genie.exception.InvalidCredentialsException;
import com.twiggy.genie.exception.InvalidRegistrationException;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.UserProfileRepository;
import com.twiggy.genie.security.JwtService;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Customer registration. Public registration can only create a CUSTOMER.
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    static final BigDecimal DEFAULT_CONFIRMATION_THRESHOLD = new BigDecimal("2000.00");
    private static final int BCRYPT_MAX_PASSWORD_BYTES = 72;
    private static final String DUMMY_PASSWORD_HASH =
            "$2a$10$UdiMYT2tZ1aZ5KOcE7hNPOH5Kbna6m.pVxzggTWHxd5wY8wD7Ge9u";

    private final AppUserRepository appUserRepository;
    private final UserProfileRepository userProfileRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final RefreshTokenService refreshTokenService;

    @Transactional
    public RegistrationResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (appUserRepository.existsByEmail(email)) {
            throw new DuplicateEmailException();
        }
        if (request.phone() != null && appUserRepository.existsByPhone(request.phone())) {
            throw new DuplicatePhoneException();
        }
        if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_PASSWORD_BYTES) {
            throw new InvalidRegistrationException("Password must not exceed 72 bytes");
        }

        Instant now = Instant.now();
        AppUser user = new AppUser(
                UUID.randomUUID(),
                email,
                passwordEncoder.encode(request.password()),
                request.displayName(),
                request.phone(),
                AccountStatus.ACTIVE,
                false,
                now,
                now);
        // Public registration never accepts a caller-supplied role.
        user.addRole(UserRole.ROLE_CUSTOMER);

        try {
            // Flush now so unique constraints are translated inside this
            // transaction instead of surfacing at commit time.
            appUserRepository.saveAndFlush(user);
        } catch (DataIntegrityViolationException ex) {
            if (isEmailUniqueViolation(ex)) {
                throw new DuplicateEmailException();
            }
            if (isPhoneUniqueViolation(ex)) {
                throw new DuplicatePhoneException();
            }
            throw ex;
        }

        userProfileRepository.save(new UserProfile(
                user,
                null,
                null,
                null,
                DEFAULT_CONFIRMATION_THRESHOLD,
                now,
                now));

        return new RegistrationResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                UserRole.ROLE_CUSTOMER,
                user.getStatus());
    }

    /**
     * Authenticates a customer and issues a new access/refresh token pair.
     *
     * <p>Newly registered users are {@code ACTIVE} with
     * {@code emailVerified=false}. Because the schema has no pending-verification
     * status and no verification flow exists yet, login intentionally checks
     * only {@code ACTIVE} status and does not block unverified emails.
     */
    @Transactional
    public LoginResponse login(LoginRequest request) {
        if (request.password().getBytes(StandardCharsets.UTF_8).length > BCRYPT_MAX_PASSWORD_BYTES) {
            throw new InvalidCredentialsException();
        }
        String email = normalizeEmail(request.email());
        AppUser user = appUserRepository.findByEmail(email).orElse(null);
        if (user == null) {
            // Perform a BCrypt comparison anyway to reduce timing differences
            // between unknown emails and wrong passwords.
            passwordEncoder.matches(request.password(), DUMMY_PASSWORD_HASH);
            throw new InvalidCredentialsException();
        }
        if (!user.verifyPassword(request.password(), passwordEncoder)) {
            throw new InvalidCredentialsException();
        }
        if (user.getStatus() != AccountStatus.ACTIVE) {
            throw new AccountUnavailableException();
        }

        JwtService.IssuedAccessToken accessToken = jwtService.issueAccessToken(user);
        RefreshTokenService.IssuedRefreshToken refreshToken =
                refreshTokenService.issueForNewSession(user);

        return new LoginResponse(
                accessToken.token(),
                refreshToken.token(),
                "Bearer",
                accessToken.expiresInSeconds());
    }

    private static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }

    private static boolean isEmailUniqueViolation(DataIntegrityViolationException ex) {
        String detail = ex.getMostSpecificCause().getMessage();
        return detail != null && detail.contains("uk_app_users_email");
    }

    private static boolean isPhoneUniqueViolation(DataIntegrityViolationException ex) {
        String detail = ex.getMostSpecificCause().getMessage();
        return detail != null && detail.contains("ix_app_users_phone_unique");
    }
}
