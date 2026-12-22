package com.twiggy.genie.repository;

import com.twiggy.genie.entity.RefreshTokenFamily;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface RefreshTokenFamilyRepository extends JpaRepository<RefreshTokenFamily, UUID> {

    List<RefreshTokenFamily> findByUserIdAndRevokedAtIsNull(UUID userId);
}
