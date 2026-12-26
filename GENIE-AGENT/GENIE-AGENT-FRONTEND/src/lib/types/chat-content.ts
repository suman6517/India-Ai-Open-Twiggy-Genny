import type { Address } from "@/lib/types/address";
import type { Cart, CheckoutPreview, MenuDish, OrderStatus, OrderTracking, RestaurantSummary } from "@/lib/types/food";

// Explicit frontend-side structured blocks. These are rendered ONLY when provided
// as structured data (e.g. future backend contract). Never parsed from Markdown.

export type RestaurantsBlock = {
  type: "restaurants";
  restaurants: RestaurantSummary[];
};

export type RestaurantDetailsBlock = {
  type: "restaurant_details";
  restaurant: RestaurantSummary;
};

export type MenuBlock = {
  type: "menu";
  restaurantName?: string;
  dishes: MenuDish[];
};

export type CartBlock = {
  type: "cart";
  cart: Cart;
};

export type CheckoutPreviewBlock = {
  type: "checkout_preview";
  preview: CheckoutPreview;
};

export type OrderSummaryBlock = {
  type: "order_summary";
  order: OrderStatus;
};

export type OrderTrackingBlock = {
  type: "order_tracking";
  tracking: OrderTracking;
};

export type AddressesBlock = {
  type: "addresses";
  addresses: Address[];
};

export type AddressDetailsBlock = {
  type: "address_details";
  address: Address;
  deleted?: boolean;
};

export type ChatStructuredBlock =
  | RestaurantsBlock
  | RestaurantDetailsBlock
  | MenuBlock
  | CartBlock
  | CheckoutPreviewBlock
  | OrderSummaryBlock
  | OrderTrackingBlock
  | AddressesBlock
  | AddressDetailsBlock;

export type UnknownChatBlock = { type: string; [key: string]: unknown };

function isObj(v: unknown): v is Record<string, unknown> {
  return typeof v === "object" && v !== null && !Array.isArray(v);
}
function isStr(v: unknown): v is string { return typeof v === "string"; }
function isArr(v: unknown): v is unknown[] { return Array.isArray(v); }

function asRestaurant(v: unknown): RestaurantSummary | null {
  if (!isObj(v) || !isStr(v.id) || !isStr(v.name)) return null;
  return v as unknown as RestaurantSummary;
}
function asDish(v: unknown): MenuDish | null {
  if (!isObj(v) || !isStr(v.id) || !isStr(v.name)) return null;
  return v as unknown as MenuDish;
}

function asAddress(v: unknown): Address | null {
  if (!isObj(v) || !isStr(v.id)) return null;
  const a: Address = { id: v.id };
  if (isStr(v.label)) a.label = v.label;
  if (isStr(v.line1)) a.line1 = v.line1;
  if (isStr(v.line2)) a.line2 = v.line2;
  if (isStr(v.city)) a.city = v.city;
  if (isStr(v.state)) a.state = v.state;
  if (isStr(v.postalCode)) a.postalCode = v.postalCode;
  if (isStr(v.contactPhone)) a.contactPhone = v.contactPhone;
  if (typeof v.isDefault === "boolean") a.isDefault = v.isDefault;
  return a;
}

export function normalizeStructuredBlocks(input: unknown): ChatStructuredBlock[] {
  if (!isArr(input)) return [];
  const out: ChatStructuredBlock[] = [];
  for (const item of input) {
    if (!isObj(item) || !isStr(item.type)) continue;
    switch (item.type) {
      case "restaurants": {
        const restaurants = isArr(item.restaurants) ? item.restaurants.map(asRestaurant).filter((x): x is RestaurantSummary => x !== null) : null;
        if (restaurants) out.push({ type: "restaurants", restaurants });
        break;
      }
      case "restaurant_details": {
        const restaurant = asRestaurant(item.restaurant);
        if (restaurant) out.push({ type: "restaurant_details", restaurant });
        break;
      }
      case "menu": {
        const dishes = isArr(item.dishes) ? item.dishes.map(asDish).filter((x): x is MenuDish => x !== null) : null;
        if (dishes) out.push({ type: "menu", restaurantName: isStr(item.restaurantName) ? item.restaurantName : undefined, dishes });
        break;
      }
      case "cart": {
        if (isObj(item.cart) && isArr(item.cart.restaurantGroups)) out.push({ type: "cart", cart: item.cart as unknown as Cart });
        break;
      }
      case "checkout_preview": {
        if (isObj(item.preview) && isArr(item.preview.restaurantGroups)) out.push({ type: "checkout_preview", preview: item.preview as unknown as CheckoutPreview });
        break;
      }
      case "order_summary": {
        if (isObj(item.order) && isStr(item.order.orderId)) out.push({ type: "order_summary", order: item.order as unknown as OrderStatus });
        break;
      }
      case "order_tracking": {
        if (isObj(item.tracking) && isStr(item.tracking.orderId) && isStr(item.tracking.status)) out.push({ type: "order_tracking", tracking: item.tracking as unknown as OrderTracking });
        break;
      }
      case "addresses": {
        const addresses = isArr(item.addresses) ? item.addresses.map(asAddress).filter((x): x is Address => x !== null) : null;
        if (addresses) out.push({ type: "addresses", addresses });
        break;
      }
      case "address_details": {
        const address = asAddress(item.address);
        if (address) out.push({ type: "address_details", address, deleted: typeof item.deleted === "boolean" ? item.deleted : undefined });
        break;
      }
      default:
        // Unknown block types are ignored safely.
        break;
    }
  }
  return out;
}
