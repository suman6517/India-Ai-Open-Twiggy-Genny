package com.twiggy.genie.address.service;

import com.twiggy.genie.address.dto.request.CreateAddressRequest;
import com.twiggy.genie.address.dto.request.UpdateAddressRequest;
import com.twiggy.genie.address.dto.response.AddressResponse;
import com.twiggy.genie.address.mapper.DeliveryAddressMapper;
import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.DeliveryAddress;
import com.twiggy.genie.exception.AddressNotFoundException;
import com.twiggy.genie.exception.InvalidAddressException;
import com.twiggy.genie.exception.UserNotFoundException;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.DeliveryAddressRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DeliveryAddressService {

    private static final Comparator<DeliveryAddress> LIST_ORDER =
            Comparator.comparing(DeliveryAddress::isDefault).reversed()
                    .thenComparing(DeliveryAddress::getCreatedAt)
                    .thenComparing(DeliveryAddress::getId);

    private final DeliveryAddressRepository deliveryAddressRepository;
    private final AppUserRepository appUserRepository;
    private final DeliveryAddressMapper deliveryAddressMapper;

    @Transactional
    public AddressResponse create(UUID userId, CreateAddressRequest request) {
        validateCoordinatePair(request.lat(), request.lng());
        lockUserAddressMutations(userId);
        AppUser user = appUserRepository.getReferenceById(userId);
        Instant now = Instant.now();

        List<DeliveryAddress> active =
                deliveryAddressRepository.findActiveByUserIdForUpdate(userId);
        boolean makeDefault = request.isDefault() || active.isEmpty();
        if (makeDefault) {
            active.forEach(address -> address.clearDefault(now));
            // Flush the clears before inserting the new default so the partial
            // unique index never sees two active defaults.
            deliveryAddressRepository.flush();
        }

        DeliveryAddress address = new DeliveryAddress(
                UUID.randomUUID(),
                user,
                request.label(),
                request.line1(),
                request.line2(),
                request.city(),
                request.state(),
                request.postalCode(),
                request.lat(),
                request.lng(),
                request.contactPhone(),
                makeDefault,
                true,
                now,
                now);
        return deliveryAddressMapper.toResponse(deliveryAddressRepository.saveAndFlush(address));
    }

    public List<AddressResponse> list(UUID userId) {
        return deliveryAddressRepository.findByUserIdAndIsActiveTrue(userId).stream()
                .sorted(LIST_ORDER)
                .map(deliveryAddressMapper::toResponse)
                .toList();
    }

    public AddressResponse get(UUID userId, UUID addressId) {
        return deliveryAddressRepository
                .findByIdAndUserIdAndIsActiveTrue(addressId, userId)
                .map(deliveryAddressMapper::toResponse)
                .orElseThrow(AddressNotFoundException::new);
    }

    @Transactional
    public AddressResponse update(UUID userId, UUID addressId, UpdateAddressRequest request) {
        validateCoordinatePair(request.lat(), request.lng());
        lockUserAddressMutations(userId);
        DeliveryAddress address = deliveryAddressRepository
                .findActiveByIdAndUserIdForUpdate(addressId, userId)
                .orElseThrow(AddressNotFoundException::new);
        address.updateDetails(
                request.label(),
                request.line1(),
                request.line2(),
                request.city(),
                request.state(),
                request.postalCode(),
                request.lat(),
                request.lng(),
                request.contactPhone(),
                Instant.now());
        return deliveryAddressMapper.toResponse(address);
    }

    @Transactional
    public void deactivate(UUID userId, UUID addressId) {
        lockUserAddressMutations(userId);
        List<DeliveryAddress> active =
                deliveryAddressRepository.findActiveByUserIdForUpdate(userId);
        DeliveryAddress address = active.stream()
                .filter(candidate -> candidate.getId().equals(addressId))
                .findFirst()
                .orElseThrow(AddressNotFoundException::new);
        boolean wasDefault = address.isDefault();
        Instant now = Instant.now();
        address.deactivate(now);
        // Release the partial unique index before promoting a replacement.
        deliveryAddressRepository.flush();
        if (wasDefault) {
            active.stream()
                    .filter(candidate -> !candidate.getId().equals(addressId))
                    .min(Comparator.comparing(DeliveryAddress::getCreatedAt)
                            .thenComparing(DeliveryAddress::getId))
                    .ifPresent(replacement -> replacement.markDefault(now));
        }
    }

    /**
     * Sets exactly one active default. All of the user's active addresses are
     * locked in a stable order, so concurrent default changes serialize.
     */
    @Transactional
    public AddressResponse setDefault(UUID userId, UUID addressId) {
        lockUserAddressMutations(userId);
        List<DeliveryAddress> active =
                deliveryAddressRepository.findActiveByUserIdForUpdate(userId);
        DeliveryAddress target = active.stream()
                .filter(address -> address.getId().equals(addressId))
                .findFirst()
                .orElseThrow(AddressNotFoundException::new);
        Instant now = Instant.now();
        for (DeliveryAddress address : active) {
            if (!address.getId().equals(target.getId())) {
                address.clearDefault(now);
            }
        }
        // Flush the clears before setting the new default so the partial unique
        // index never sees two active defaults.
        deliveryAddressRepository.flush();
        target.markDefault(now);
        return deliveryAddressMapper.toResponse(target);
    }

    private void lockUserAddressMutations(UUID userId) {
        deliveryAddressRepository.lockUserForAddressMutation(userId)
                .orElseThrow(UserNotFoundException::new);
    }

    private void validateCoordinatePair(BigDecimal lat, BigDecimal lng) {
        if ((lat == null) != (lng == null)) {
            throw new InvalidAddressException("Latitude and longitude must be provided together");
        }
    }
}
