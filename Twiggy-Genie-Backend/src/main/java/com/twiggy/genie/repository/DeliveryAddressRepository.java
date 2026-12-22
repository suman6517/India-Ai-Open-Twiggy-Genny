package com.twiggy.genie.repository;

import com.twiggy.genie.entity.DeliveryAddress;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface DeliveryAddressRepository extends JpaRepository<DeliveryAddress, UUID> {

    List<DeliveryAddress> findByUserIdAndIsActiveTrue(UUID userId);

    Optional<DeliveryAddress> findByUserIdAndIsDefaultTrueAndIsActiveTrue(UUID userId);
}
