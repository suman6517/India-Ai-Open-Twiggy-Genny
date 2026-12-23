package com.twiggy.genie.cart.service;

import com.twiggy.genie.cart.dto.request.AddCartItemRequest;
import com.twiggy.genie.cart.dto.request.UpdateCartItemRequest;
import com.twiggy.genie.cart.dto.response.CartResponse;
import com.twiggy.genie.cart.mapper.CartMapper;
import com.twiggy.genie.entity.AppUser;
import com.twiggy.genie.entity.Cart;
import com.twiggy.genie.entity.CartItem;
import com.twiggy.genie.entity.Dish;
import com.twiggy.genie.entity.Restaurant;
import com.twiggy.genie.entity.UserProfile;
import com.twiggy.genie.enums.Allergen;
import com.twiggy.genie.enums.CartStatus;
import com.twiggy.genie.enums.DietType;
import com.twiggy.genie.enums.VegType;
import com.twiggy.genie.exception.CartBusinessException;
import com.twiggy.genie.exception.CartConflictException;
import com.twiggy.genie.exception.CartItemNotFoundException;
import com.twiggy.genie.exception.DishNotFoundException;
import com.twiggy.genie.exception.UserNotFoundException;
import com.twiggy.genie.exception.UserProfileNotFoundException;
import com.twiggy.genie.repository.AppUserRepository;
import com.twiggy.genie.repository.CartItemRepository;
import com.twiggy.genie.repository.CartRepository;
import com.twiggy.genie.repository.DishRepository;
import com.twiggy.genie.repository.UserProfileRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class CartService {

    private static final int MAX_ITEM_QUANTITY = 999;

    private final CartRepository cartRepository;
    private final CartItemRepository cartItemRepository;
    private final CartMapper cartMapper;
    private final AppUserRepository appUserRepository;
    private final UserProfileRepository userProfileRepository;
    private final DishRepository dishRepository;

    public CartResponse getCart(UUID userId) {
        Optional<Cart> cartOptional = cartRepository
                .findFirstByUserIdAndStatusOrderByCreatedAtDescIdDesc(userId, CartStatus.ACTIVE);
        if (cartOptional.isEmpty()) {
            return cartMapper.empty();
        }
        Cart cart = cartOptional.get();
        List<CartItem> items = cartItemRepository.findByCartId(cart.getId());
        return cartMapper.toResponse(cart, items);
    }

    @Transactional
    public CartResponse addItem(UUID userId, AddCartItemRequest request) {
        AppUser user = requireUser(userId);
        UserProfile profile = requireProfile(userId);
        Dish dish = dishRepository.findDetailById(request.dishId())
                .orElseThrow(DishNotFoundException::new);
        validateDishForCart(user, profile, dish);
        validateQuantity(request.quantity());

        lockUserForCartMutation(userId);
        Cart cart = getOrCreateCartForUpdate(user);

        if (cart.getRestaurant() != null
                && !cart.getRestaurant().getId().equals(dish.getRestaurant().getId())) {
            throw new CartBusinessException(
                    "Cart already contains dishes from restaurant "
                            + cart.getRestaurant().getName()
                            + "; clear the cart before adding dishes from "
                            + dish.getRestaurant().getName());
        }
        if (cart.getRestaurant() == null) {
            cart.assignRestaurant(dish.getRestaurant());
        }

        Instant now = Instant.now();
        List<CartItem> items = cartItemRepository.findByCartId(cart.getId());
        CartItem existing = findItem(items, dish.getId());
        BigDecimal currentSubtotal = calculateSubtotal(items);

        if (existing == null) {
            BigDecimal lineSubtotal = lineSubtotal(dish.getPrice(), request.quantity());
            validateBudget(profile, currentSubtotal.add(lineSubtotal));
            CartItem item = new CartItem(
                    UUID.randomUUID(),
                    cart,
                    dish,
                    request.quantity(),
                    dish.getPrice(),
                    now,
                    now);
            items.add(cartItemRepository.save(item));
        } else {
            long newQuantity = (long) existing.getQuantity() + request.quantity();
            if (newQuantity > MAX_ITEM_QUANTITY) {
                throw new CartBusinessException(
                        "Quantity exceeds the maximum of " + MAX_ITEM_QUANTITY);
            }
            BigDecimal newSubtotal = currentSubtotal
                    .subtract(lineSubtotal(existing))
                    .add(lineSubtotal(dish.getPrice(), (int) newQuantity));
            validateBudget(profile, newSubtotal);
            existing.updateUnitPriceSnapshot(dish.getPrice());
            existing.updateQuantity((int) newQuantity, now);
        }

        cart.touch(now);
        return cartMapper.toResponse(cart, items);
    }

    @Transactional
    public CartResponse updateItem(UUID userId, UUID itemId, UpdateCartItemRequest request) {
        Cart cart = requireActiveCartForUpdate(userId);
        CartItem item = cartItemRepository.findByIdAndCartId(itemId, cart.getId())
                .orElseThrow(CartItemNotFoundException::new);
        AppUser user = requireUser(userId);
        UserProfile profile = requireProfile(userId);
        validateDishForCart(user, profile, item.getDish());
        validateQuantity(request.quantity());

        List<CartItem> items = cartItemRepository.findByCartId(cart.getId());
        BigDecimal currentSubtotal = calculateSubtotal(items);
        BigDecimal newSubtotal = currentSubtotal
                .subtract(lineSubtotal(item))
                .add(lineSubtotal(item.getDish().getPrice(), request.quantity()));
        validateBudget(profile, newSubtotal);

        Instant now = Instant.now();
        item.updateUnitPriceSnapshot(item.getDish().getPrice());
        item.updateQuantity(request.quantity(), now);
        cart.touch(now);
        return cartMapper.toResponse(cart, items);
    }

    @Transactional
    public CartResponse removeItem(UUID userId, UUID itemId) {
        Cart cart = requireActiveCartForUpdate(userId);
        CartItem item = cartItemRepository.findByIdAndCartId(itemId, cart.getId())
                .orElseThrow(CartItemNotFoundException::new);
        List<CartItem> items = cartItemRepository.findByCartId(cart.getId());

        cartItemRepository.delete(item);
        for (int i = 0; i < items.size(); i++) {
            if (items.get(i).getId().equals(itemId)) {
                items.remove(i);
                break;
            }
        }
        Instant now = Instant.now();
        if (items.isEmpty()) {
            cart.clearRestaurant();
        }
        cart.touch(now);
        return cartMapper.toResponse(cart, items);
    }

    @Transactional
    public CartResponse clearCart(UUID userId) {
        Optional<Cart> cartOptional = cartRepository
                .findByUserIdAndStatusForUpdate(userId, CartStatus.ACTIVE);
        if (cartOptional.isEmpty()) {
            return cartMapper.empty();
        }
        Cart cart = cartOptional.get();
        cartItemRepository.deleteByCartId(cart.getId());
        cart.clearRestaurant();
        cart.touch(Instant.now());
        return cartMapper.toResponse(cart, List.of());
    }

    private Cart getOrCreateCartForUpdate(AppUser user) {
        Optional<Cart> existing = cartRepository
                .findByUserIdAndStatusForUpdate(user.getId(), CartStatus.ACTIVE);
        if (existing.isPresent()) {
            return existing.get();
        }
        Instant now = Instant.now();
        Cart cart = new Cart(
                UUID.randomUUID(), user, null, CartStatus.ACTIVE, now, now);
        try {
            return cartRepository.saveAndFlush(cart);
        } catch (DataIntegrityViolationException ex) {
            throw new CartConflictException(
                    "Cart was modified concurrently. Please retry the request.");
        }
    }

    private void lockUserForCartMutation(UUID userId) {
        cartRepository.lockUserForCartMutation(userId)
                .orElseThrow(UserNotFoundException::new);
    }

    private void validateQuantity(int quantity) {
        if (quantity > MAX_ITEM_QUANTITY) {
            throw new CartBusinessException(
                    "Quantity exceeds the maximum of " + MAX_ITEM_QUANTITY);
        }
    }

    private Cart requireActiveCartForUpdate(UUID userId) {
        return cartRepository.findByUserIdAndStatusForUpdate(userId, CartStatus.ACTIVE)
                .orElseThrow(CartItemNotFoundException::new);
    }

    private AppUser requireUser(UUID userId) {
        return appUserRepository.findById(userId).orElseThrow(UserNotFoundException::new);
    }

    private UserProfile requireProfile(UUID userId) {
        return userProfileRepository.findByUserId(userId)
                .orElseThrow(UserProfileNotFoundException::new);
    }

    private void validateDishForCart(AppUser user, UserProfile profile, Dish dish) {
        Restaurant restaurant = dish.getRestaurant();
        if (!restaurant.isOpen()) {
            throw new CartBusinessException("Restaurant is currently closed");
        }
        if (!dish.isAvailable()) {
            throw new CartBusinessException("Dish is not available");
        }
        validateDietaryPreference(profile.getDietType(), dish);
        validateAllergens(user, dish);
    }

    private void validateDietaryPreference(DietType dietType, Dish dish) {
        if (dietType == null) {
            return;
        }
        boolean allowed = switch (dietType) {
            case VEG -> dish.getVegType() == VegType.VEG;
            case NONVEG -> true;
            case EGG -> dish.getVegType() == VegType.VEG || dish.getVegType() == VegType.EGG;
            case JAIN -> dish.getVegType() == VegType.VEG && dish.isJainFriendly();
        };
        if (!allowed) {
            throw new CartBusinessException(
                    "Dish does not match your saved dietary preference " + dietType);
        }
    }

    private void validateAllergens(AppUser user, Dish dish) {
        Set<Allergen> customerAllergens = user.getAllergens();
        if (customerAllergens.isEmpty()) {
            return;
        }
        Set<Allergen> dishAllergens = dish.getAllergens();
        if (dishAllergens.isEmpty()) {
            // Empty means undeclared/unknown, never confirmed allergen-free.
            throw new CartBusinessException(
                    "Dish allergen information is unavailable and cannot be considered safe");
        }
        // Non-empty declarations may still be partial; this checks only
        // declared conflicts and is not a completeness guarantee.
        List<String> conflicts = new ArrayList<>();
        for (Allergen allergen : customerAllergens) {
            if (dishAllergens.contains(allergen)) {
                conflicts.add(allergen.getDbValue());
            }
        }
        if (!conflicts.isEmpty()) {
            conflicts.sort(String::compareTo);
            throw new CartBusinessException(
                    "Dish contains your saved allergen(s): " + String.join(", ", conflicts));
        }
    }

    private void validateBudget(UserProfile profile, BigDecimal subtotal) {
        BigDecimal budget = profile.getBudgetLimit();
        if (budget != null && subtotal.compareTo(budget) > 0) {
            throw new CartBusinessException(
                    "Cart subtotal " + subtotal.toPlainString()
                            + " exceeds your budget of " + budget.toPlainString());
        }
    }

    private CartItem findItem(List<CartItem> items, String dishId) {
        for (CartItem item : items) {
            if (item.getDish().getId().equals(dishId)) {
                return item;
            }
        }
        return null;
    }

    private BigDecimal calculateSubtotal(List<CartItem> items) {
        BigDecimal subtotal = BigDecimal.ZERO;
        for (CartItem item : items) {
            subtotal = subtotal.add(lineSubtotal(item));
        }
        return subtotal.setScale(2, RoundingMode.HALF_UP);
    }

    private BigDecimal lineSubtotal(CartItem item) {
        return lineSubtotal(item.getUnitPriceSnapshot(), item.getQuantity());
    }

    private BigDecimal lineSubtotal(BigDecimal unitPrice, int quantity) {
        return unitPrice.multiply(BigDecimal.valueOf(quantity))
                .setScale(2, RoundingMode.HALF_UP);
    }
}
