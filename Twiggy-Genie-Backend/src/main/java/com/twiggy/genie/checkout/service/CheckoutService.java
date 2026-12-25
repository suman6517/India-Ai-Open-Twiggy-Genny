package com.twiggy.genie.checkout.service;

import com.twiggy.genie.cart.service.DishEligibilityValidator;
import com.twiggy.genie.checkout.dto.request.PlaceOrderRequest;
import com.twiggy.genie.checkout.dto.response.CheckoutItemPreviewResponse;
import com.twiggy.genie.checkout.dto.response.CheckoutPreviewResponse;
import com.twiggy.genie.checkout.dto.response.CheckoutRestaurantPreviewResponse;
import com.twiggy.genie.checkout.mapper.CheckoutMapper;
import com.twiggy.genie.config.PricingProperties;
import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.Cart;
import com.twiggy.genie.entity.CartItem;
import com.twiggy.genie.entity.CheckoutConfirmation;
import com.twiggy.genie.entity.CheckoutGroup;
import com.twiggy.genie.entity.CheckoutGroupItem;
import com.twiggy.genie.entity.CustomerOrder;
import com.twiggy.genie.entity.DeliveryAddress;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.OrderStatusHistory;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.entity.UserProfile;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.CartStatus;
import com.twiggy.genie.exception.AddressNotFoundException;
import com.twiggy.genie.exception.CartBusinessException;
import com.twiggy.genie.exception.CheckoutConflictException;
import com.twiggy.genie.exception.CheckoutNotFoundException;
import com.twiggy.genie.exception.InvalidOrderStateException;
import com.twiggy.genie.exception.UserNotFoundException;
import com.twiggy.genie.exception.UserProfileNotFoundException;
import com.twiggy.genie.order.dto.response.CheckoutDetailResponse;
import com.twiggy.genie.order.dto.response.OrderDetailResponse;
import com.twiggy.genie.order.mapper.OrderMapper;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.CartItemRepository;
import com.twiggy.genie.repository.CartRepository;
import com.twiggy.genie.repository.CheckoutConfirmationRepository;
import com.twiggy.genie.repository.CheckoutGroupItemRepository;
import com.twiggy.genie.repository.CheckoutGroupRepository;
import com.twiggy.genie.repository.CustomerOrderRepository;
import com.twiggy.genie.repository.DeliveryAddressRepository;
import com.twiggy.genie.repository.DishRepository;
import com.twiggy.genie.repository.OrderItemRepository;
import com.twiggy.genie.repository.OrderStatusHistoryRepository;
import com.twiggy.genie.repository.UserProfileRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@Transactional(readOnly = true)
public class CheckoutService {

    private static final BigDecimal MAX_MONEY = new BigDecimal("99999999.99");

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final DishRepository dishRepository;
    private final AppUserRepository appUserRepository;
    private final UserProfileRepository userProfileRepository;
    private final DeliveryAddressRepository deliveryAddressRepository;
    private final CheckoutGroupRepository checkoutGroupRepository;
    private final CheckoutGroupItemRepository checkoutGroupItemRepository;
    private final CheckoutConfirmationRepository checkoutConfirmationRepository;
    private final CustomerOrderRepository customerOrderRepository;
    private final OrderItemRepository orderItemRepository;
    private final OrderStatusHistoryRepository orderStatusHistoryRepository;
    private final DishEligibilityValidator dishEligibilityValidator;
    private final CheckoutFulfillmentService checkoutFulfillmentService;
    private final PricingProperties pricingProperties;
    private final CheckoutMapper checkoutMapper;
    private final OrderMapper orderMapper;
    private final Clock clock;
    private final Duration confirmationTtl;

    public CheckoutService(
            CartRepository cartRepository,
            CartItemRepository cartItemRepository,
            DishRepository dishRepository,
            AppUserRepository appUserRepository,
            UserProfileRepository userProfileRepository,
            DeliveryAddressRepository deliveryAddressRepository,
            CheckoutGroupRepository checkoutGroupRepository,
            CheckoutGroupItemRepository checkoutGroupItemRepository,
            CheckoutConfirmationRepository checkoutConfirmationRepository,
            CustomerOrderRepository customerOrderRepository,
            OrderItemRepository orderItemRepository,
            OrderStatusHistoryRepository orderStatusHistoryRepository,
            DishEligibilityValidator dishEligibilityValidator,
            CheckoutFulfillmentService checkoutFulfillmentService,
            PricingProperties pricingProperties,
            CheckoutMapper checkoutMapper,
            OrderMapper orderMapper,
            Clock clock,
            @Value("${twiggy.checkout.confirmation-ttl-minutes:15}") long confirmationTtlMinutes) {
        if (confirmationTtlMinutes <= 0) {
            throw new IllegalArgumentException("Checkout confirmation TTL must be positive");
        }
        this.cartRepository = cartRepository;
        this.cartItemRepository = cartItemRepository;
        this.dishRepository = dishRepository;
        this.appUserRepository = appUserRepository;
        this.userProfileRepository = userProfileRepository;
        this.deliveryAddressRepository = deliveryAddressRepository;
        this.checkoutGroupRepository = checkoutGroupRepository;
        this.checkoutGroupItemRepository = checkoutGroupItemRepository;
        this.checkoutConfirmationRepository = checkoutConfirmationRepository;
        this.customerOrderRepository = customerOrderRepository;
        this.orderItemRepository = orderItemRepository;
        this.orderStatusHistoryRepository = orderStatusHistoryRepository;
        this.dishEligibilityValidator = dishEligibilityValidator;
        this.checkoutFulfillmentService = checkoutFulfillmentService;
        this.pricingProperties = pricingProperties;
        this.checkoutMapper = checkoutMapper;
        this.orderMapper = orderMapper;
        this.clock = clock;
        this.confirmationTtl = Duration.ofMinutes(confirmationTtlMinutes);
    }

    @Transactional
    public CheckoutPreviewResponse preview(UUID userId, UUID addressId) {
        Cart cart = cartRepository
                .findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(userId, CartStatus.ACTIVE)
                .orElseThrow(() -> new CartBusinessException("Cart is empty"));
        List<CartItem> items = cartItemRepository.findByCartId(cart.getId());
        if (items.isEmpty()) {
            throw new CartBusinessException("Cart is empty");
        }
        AppUser user = requireUser(userId);
        UserProfile profile = requireProfile(userId);
        DeliveryAddress address = requireAddress(userId, addressId);
        initializeAllergens(items);

        CheckoutCalculation calculation = calculate(items, user, profile);
        boolean confirmationRequired = calculation.grandTotal()
                .compareTo(profile.getConfirmationThreshold()) > 0;

        Instant now = Instant.now(clock);
        Instant expiresAt = now.plus(confirmationTtl);
        UUID confirmationId = UUID.randomUUID();
        String tokenHash = hashToken(confirmationId);
        String snapshotHash = snapshotHash(cart, address, calculation);

        CheckoutConfirmation confirmation = new CheckoutConfirmation(
                UUID.randomUUID(),
                user,
                cart,
                cart.getVersion(),
                address,
                tokenHash,
                pricingProperties.currency(),
                calculation.itemTotal(),
                calculation.deliveryFee(),
                calculation.taxes(),
                calculation.grandTotal(),
                snapshotHash,
                expiresAt,
                now,
                now);
        checkoutConfirmationRepository.save(confirmation);

        return toPreview(cart, address, calculation, confirmationRequired,
                confirmationId, expiresAt);
    }

    @Transactional
    public CheckoutDetailResponse placeOrder(UUID userId, PlaceOrderRequest request) {
        Instant now = Instant.now(clock);
        String tokenHash = hashToken(request.confirmationId());

        CheckoutConfirmation confirmation = checkoutConfirmationRepository
                .findByConfirmationTokenHashForUpdate(tokenHash)
                .orElseThrow(() -> new CheckoutConflictException("Invalid or expired confirmation"));
        if (!confirmation.getUser().getId().equals(userId)) {
            throw new CheckoutNotFoundException();
        }
        if (confirmation.isUsed()) {
            CheckoutGroup usedGroup = confirmation.getUsedCheckoutGroup();
            if (usedGroup == null || !usedGroup.getUser().getId().equals(userId)) {
                throw new CheckoutConflictException("Confirmation has already been used");
            }
            return getCheckout(userId, usedGroup.getId());
        }
        if (confirmation.isExpired(now)) {
            throw new CheckoutConflictException("Confirmation has expired");
        }
        if (!confirmation.getDeliveryAddress().getId().equals(request.addressId())) {
            throw new CheckoutConflictException(
                    "Confirmation does not match the selected delivery address");
        }

        Cart cart = cartRepository
                .findByUserIdAndStatusForUpdate(userId, CartStatus.ACTIVE)
                .orElseThrow(() -> new CheckoutConflictException(
                        "Cart is empty or has already been checked out"));
        if (!cart.getId().equals(confirmation.getCart().getId())) {
            throw new CheckoutConflictException("Confirmation does not match the active cart");
        }
        if (cart.getVersion() != confirmation.getCartVersion()) {
            throw new CheckoutConflictException(
                    "Cart has changed since preview. Please preview the order again");
        }
        if (checkoutGroupRepository.existsByCartId(cart.getId())) {
            throw new CheckoutConflictException("Cart has already been checked out");
        }

        List<CartItem> items = cartItemRepository.findByCartId(cart.getId());
        if (items.isEmpty()) {
            throw new CartBusinessException("Cart is empty");
        }
        AppUser user = requireUser(userId);
        UserProfile profile = requireProfile(userId);
        DeliveryAddress address = requireAddress(userId, request.addressId());
        initializeAllergens(items);
        CheckoutCalculation calculation = calculate(items, user, profile);

        String currentSnapshotHash = snapshotHash(cart, address, calculation);
        if (!currentSnapshotHash.equals(confirmation.getSnapshotHash())
                || calculation.itemTotal().compareTo(confirmation.getItemTotal()) != 0
                || calculation.deliveryFee().compareTo(confirmation.getDeliveryFee()) != 0
                || calculation.taxes().compareTo(confirmation.getTaxes()) != 0
                || calculation.grandTotal().compareTo(confirmation.getGrandTotal()) != 0
                || !pricingProperties.currency().equals(confirmation.getCurrency())) {
            throw new CheckoutConflictException(
                    "Order details have changed since preview. Please preview the order again");
        }

        CheckoutGroup group = new CheckoutGroup(
                UUID.randomUUID(),
                user,
                cart,
                cart.getVersion(),
                calculation.itemTotal(),
                calculation.deliveryFee(),
                calculation.taxes(),
                calculation.grandTotal(),
                pricingProperties.currency(),
                now,
                now);
        group.captureDeliveryAddress(address, now);
        group.capturePricing(
                pricingProperties.deliveryFeePerRestaurant(), pricingProperties.taxRate());
        try {
            checkoutGroupRepository.saveAndFlush(group);
        } catch (DataIntegrityViolationException ex) {
            String detail = ex.getMostSpecificCause().getMessage();
            if (detail != null && detail.contains("uk_checkout_groups_cart_id")) {
                throw new CheckoutConflictException("Cart has already been checked out");
            }
            throw ex;
        }

        List<CheckoutGroupItem> groupItems = new ArrayList<>();
        for (RestaurantCalculation restaurantCalculation : calculation.restaurantGroups()) {
            for (CheckoutLine line : restaurantCalculation.lines) {
                Dish dish = line.cartItem.getDish();
                CheckoutGroupItem groupItem = new CheckoutGroupItem(
                        UUID.randomUUID(),
                        group,
                        restaurantCalculation.restaurant,
                        dish,
                        dish.getName(),
                        dish.getVegType(),
                        dish.isJainFriendly(),
                        dish.getSpiceLevel(),
                        line.unitPrice,
                        line.cartItem.getQuantity(),
                        line.lineTotal,
                        now);
                for (Allergen allergen : dish.getAllergens()) {
                    groupItem.addAllergenSnapshot(allergen);
                }
                groupItems.add(groupItem);
            }
        }
        checkoutGroupItemRepository.saveAll(groupItems);

        for (CartItem item : items) {
            item.updateUnitPriceSnapshot(item.getDish().getPrice(), now);
        }
        cart.updateStatus(CartStatus.CHECKED_OUT);
        cart.touch(now);

        checkoutFulfillmentService.fulfillIfNeeded(group.getId());
        confirmation.markUsed(group, now);
        checkoutConfirmationRepository.saveAndFlush(confirmation);

        return getCheckout(userId, group.getId());
    }

    public CheckoutDetailResponse getCheckout(UUID userId, UUID checkoutId) {
        CheckoutGroup group = checkoutGroupRepository.findByIdAndUserId(checkoutId, userId)
                .orElseThrow(CheckoutNotFoundException::new);
        List<CustomerOrder> orders = customerOrderRepository
                .findByCheckoutGroupIdOrderByCreatedAtAscIdAsc(checkoutId);
        return checkoutMapper.toDetail(group, loadOrderDetails(orders));
    }

    private List<OrderDetailResponse> loadOrderDetails(List<CustomerOrder> orders) {
        if (orders.isEmpty()) {
            return List.of();
        }
        List<UUID> orderIds = new ArrayList<>();
        for (CustomerOrder order : orders) {
            orderIds.add(order.getId());
        }
        List<com.twiggy.genie.entity.OrderItem> allItems =
                orderItemRepository.findByOrderIdInOrderByIdAsc(orderIds);
        List<OrderStatusHistory> allHistory =
                orderStatusHistoryRepository.findByOrderIdInOrderByHistorySequenceAsc(orderIds);

        Map<UUID, List<com.twiggy.genie.entity.OrderItem>> itemsByOrder = new HashMap<>();
        for (com.twiggy.genie.entity.OrderItem item : allItems) {
            UUID orderId = item.getOrder().getId();
            List<com.twiggy.genie.entity.OrderItem> orderItems = itemsByOrder.get(orderId);
            if (orderItems == null) {
                orderItems = new ArrayList<>();
                itemsByOrder.put(orderId, orderItems);
            }
            orderItems.add(item);
        }
        Map<UUID, List<OrderStatusHistory>> historyByOrder = new HashMap<>();
        for (OrderStatusHistory history : allHistory) {
            UUID orderId = history.getOrder().getId();
            List<OrderStatusHistory> orderHistory = historyByOrder.get(orderId);
            if (orderHistory == null) {
                orderHistory = new ArrayList<>();
                historyByOrder.put(orderId, orderHistory);
            }
            orderHistory.add(history);
        }

        List<OrderDetailResponse> details = new ArrayList<>();
        for (CustomerOrder order : orders) {
            details.add(orderMapper.toDetail(
                    order,
                    itemsByOrder.getOrDefault(order.getId(), List.of()),
                    historyByOrder.getOrDefault(order.getId(), List.of())));
        }
        return details;
    }

    private CheckoutCalculation calculate(List<CartItem> items, AppUser user, UserProfile profile) {
        List<RestaurantCalculation> groups = new ArrayList<>();
        BigDecimal itemTotal = BigDecimal.ZERO;
        for (CartItem item : items) {
            Dish dish = item.getDish();
            dishEligibilityValidator.validate(user, profile, dish);

            BigDecimal unitPrice = dish.getPrice().setScale(2, RoundingMode.HALF_UP);
            BigDecimal lineTotal = unitPrice
                    .multiply(BigDecimal.valueOf(item.getQuantity()))
                    .setScale(2, RoundingMode.HALF_UP);
            requireWithinMax(lineTotal, "Order item total");

            RestaurantCalculation group = findGroup(groups, dish.getRestaurant().getId());
            if (group == null) {
                group = new RestaurantCalculation(dish.getRestaurant());
                groups.add(group);
            }
            group.lines.add(new CheckoutLine(item, unitPrice, lineTotal));
            group.itemTotal = group.itemTotal.add(lineTotal);
            itemTotal = itemTotal.add(lineTotal);
        }
        itemTotal = itemTotal.setScale(2, RoundingMode.HALF_UP);
        validateBudget(profile, itemTotal);

        groups.sort((first, second) ->
                first.restaurant.getId().compareTo(second.restaurant.getId()));

        BigDecimal deliveryFee = BigDecimal.ZERO;
        BigDecimal taxes = BigDecimal.ZERO;
        BigDecimal grandTotal = BigDecimal.ZERO;
        for (RestaurantCalculation group : groups) {
            group.deliveryFee = pricingProperties.deliveryFeePerRestaurant()
                    .setScale(2, RoundingMode.HALF_UP);
            group.taxes = group.itemTotal
                    .multiply(pricingProperties.taxRate())
                    .setScale(2, RoundingMode.HALF_UP);
            group.grandTotal = group.itemTotal
                    .add(group.deliveryFee)
                    .add(group.taxes)
                    .setScale(2, RoundingMode.HALF_UP);
            requireWithinMax(group.itemTotal, "Restaurant item total");
            requireWithinMax(group.deliveryFee, "Restaurant delivery fee");
            requireWithinMax(group.taxes, "Restaurant tax");
            requireWithinMax(group.grandTotal, "Restaurant grand total");

            deliveryFee = deliveryFee.add(group.deliveryFee);
            taxes = taxes.add(group.taxes);
            grandTotal = grandTotal.add(group.grandTotal);
        }
        deliveryFee = deliveryFee.setScale(2, RoundingMode.HALF_UP);
        taxes = taxes.setScale(2, RoundingMode.HALF_UP);
        grandTotal = grandTotal.setScale(2, RoundingMode.HALF_UP);
        requireWithinMax(grandTotal, "Checkout grand total");

        return new CheckoutCalculation(groups, itemTotal, deliveryFee, taxes, grandTotal);
    }

    private CheckoutPreviewResponse toPreview(Cart cart,
                                              DeliveryAddress address,
                                              CheckoutCalculation calculation,
                                              boolean confirmationRequired,
                                              UUID confirmationId,
                                              Instant confirmationExpiresAt) {
        List<CheckoutRestaurantPreviewResponse> groups = new ArrayList<>();
        for (RestaurantCalculation group : calculation.restaurantGroups()) {
            List<CheckoutItemPreviewResponse> groupItems = new ArrayList<>();
            for (CheckoutLine line : group.lines) {
                groupItems.add(new CheckoutItemPreviewResponse(
                        line.cartItem.getDish().getId(),
                        line.cartItem.getDish().getName(),
                        line.cartItem.getQuantity(),
                        line.unitPrice,
                        line.lineTotal));
            }
            groups.add(new CheckoutRestaurantPreviewResponse(
                    group.restaurant.getId(),
                    group.restaurant.getName(),
                    List.copyOf(groupItems),
                    group.itemTotal,
                    group.deliveryFee,
                    group.taxes,
                    group.grandTotal));
        }
        return new CheckoutPreviewResponse(
                cart.getId(),
                cart.getVersion(),
                address.getId(),
                List.copyOf(groups),
                calculation.itemTotal(),
                calculation.deliveryFee(),
                calculation.taxes(),
                calculation.grandTotal(),
                pricingProperties.currency(),
                confirmationRequired,
                confirmationId,
                confirmationExpiresAt);
    }

    private String snapshotHash(Cart cart,
                                DeliveryAddress address,
                                CheckoutCalculation calculation) {
        StringBuilder canonical = new StringBuilder();
        canonical.append(cart.getId()).append('|')
                .append(cart.getVersion()).append('|')
                .append(address.getId()).append('|')
                .append(pricingProperties.currency()).append('|')
                .append(calculation.itemTotal().toPlainString()).append('|')
                .append(calculation.deliveryFee().toPlainString()).append('|')
                .append(calculation.taxes().toPlainString()).append('|')
                .append(calculation.grandTotal().toPlainString());

        List<CheckoutLine> allLines = new ArrayList<>();
        for (RestaurantCalculation group : calculation.restaurantGroups()) {
            allLines.addAll(group.lines);
        }
        allLines.sort(Comparator
                .comparing((CheckoutLine line) -> line.cartItem.getDish().getRestaurant().getId())
                .thenComparing(line -> line.cartItem.getDish().getId())
                .thenComparing(line -> line.cartItem.getId().toString()));
        for (CheckoutLine line : allLines) {
            canonical.append('|')
                    .append(line.cartItem.getDish().getRestaurant().getId()).append(':')
                    .append(line.cartItem.getDish().getId()).append(':')
                    .append(line.cartItem.getQuantity()).append(':')
                    .append(line.unitPrice.toPlainString()).append(':')
                    .append(line.lineTotal.toPlainString());
        }
        return sha256Hex(canonical.toString());
    }

    static String hashToken(UUID token) {
        if (token == null) {
            throw new CheckoutConflictException("Confirmation ID is required");
        }
        return sha256Hex(token.toString());
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(
                    digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is unavailable", ex);
        }
    }

    private void initializeAllergens(List<CartItem> items) {
        Set<String> dishIds = new LinkedHashSet<>();
        for (CartItem item : items) {
            dishIds.add(item.getDish().getId());
        }
        dishRepository.findAllByIdIn(dishIds);
    }

    private RestaurantCalculation findGroup(List<RestaurantCalculation> groups,
                                            String restaurantId) {
        for (RestaurantCalculation group : groups) {
            if (group.restaurant.getId().equals(restaurantId)) {
                return group;
            }
        }
        return null;
    }

    private void validateBudget(UserProfile profile, BigDecimal itemTotal) {
        BigDecimal budget = profile.getBudgetLimit();
        if (budget != null && itemTotal.compareTo(budget) > 0) {
            throw new CartBusinessException(
                    "Checkout subtotal " + itemTotal.toPlainString()
                            + " exceeds your budget of " + budget.toPlainString());
        }
    }

    private void requireWithinMax(BigDecimal amount, String description) {
        if (amount.compareTo(MAX_MONEY) > 0) {
            throw new CartBusinessException(description + " exceeds the supported maximum");
        }
    }

    private AppUser requireUser(UUID userId) {
        return appUserRepository.findById(userId).orElseThrow(UserNotFoundException::new);
    }

    private UserProfile requireProfile(UUID userId) {
        return userProfileRepository.findByUserId(userId)
                .orElseThrow(UserProfileNotFoundException::new);
    }

    private DeliveryAddress requireAddress(UUID userId, UUID addressId) {
        return deliveryAddressRepository.findByIdAndUserIdAndIsActiveTrue(addressId, userId)
                .orElseThrow(AddressNotFoundException::new);
    }

    private static final class RestaurantCalculation {

        private final Restaurant restaurant;
        private final List<CheckoutLine> lines = new ArrayList<>();
        private BigDecimal itemTotal = BigDecimal.ZERO;
        private BigDecimal deliveryFee = BigDecimal.ZERO;
        private BigDecimal taxes = BigDecimal.ZERO;
        private BigDecimal grandTotal = BigDecimal.ZERO;

        private RestaurantCalculation(Restaurant restaurant) {
            this.restaurant = restaurant;
        }
    }

    private record CheckoutLine(CartItem cartItem, BigDecimal unitPrice, BigDecimal lineTotal) {
    }

    private record CheckoutCalculation(
            List<RestaurantCalculation> restaurantGroups,
            BigDecimal itemTotal,
            BigDecimal deliveryFee,
            BigDecimal taxes,
            BigDecimal grandTotal) {
    }
}
