package com.twiggy.genie.user.mapper;

import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.UserProfile;
import com.twiggy.genie.user.dto.response.CurrentUserResponse;
import org.springframework.stereotype.Component;

/**
 * Maps a composite of {@link AppUser} and {@link UserProfile}.
 *
 * <p>This is intentionally explicit rather than automatic: the response must
 * never include password hashes, roles, account status or verification state.
 */
@Component
public class UserMapper {

    public CurrentUserResponse toResponse(AppUser user, UserProfile profile) {
        return new CurrentUserResponse(
                user.getId(),
                user.getEmail(),
                user.getDisplayName(),
                user.getPhone(),
                profile.getDietType(),
                profile.getCity(),
                profile.getBudgetLimit(),
                profile.getConfirmationThreshold());
    }
}
