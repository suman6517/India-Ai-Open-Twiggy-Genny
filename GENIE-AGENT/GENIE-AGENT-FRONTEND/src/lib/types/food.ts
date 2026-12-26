// Types aligned to verified MCP/backend schemas (read-only inspection).
// Reusable UI-only types for future structured rendering. Not live chat API contracts.

export type RestaurantSummary = {
  id: string;
  name: string;
  city?: string | null;
  cuisine?: string | null;
  rating?: number | string | null;
  priceBand?: number | null;
  isOpen?: boolean | null;
  openHours?: string | null;
  openTime?: string | null;
  closeTime?: string | null;
  closesNextDay?: boolean;
  description?: string | null;
};

export type MenuDish = {
  id: string;
  name: string;
  restaurantId?: string;
  restaurantName?: string;
  vegType?: "VEG" | "NONVEG" | "EGG" | string;
  jainFriendly?: boolean;
  spiceLevel?: number;
  price?: number | string | null;
  prepMinutes?: number | null;
  rating?: number | string | null;
  isAvailable?: boolean;
  allergens?: string[];
  allergensDeclared?: boolean;
};

export type CartItem = {
  itemId?: string;
  dishId: string;
  dishName: string;
  quantity: number;
  unitPrice?: number | string | null;
  subtotal?: number | string | null;
};

export type CartRestaurantGroup = {
  restaurantId: string;
  restaurantName: string;
  items: CartItem[];
  restaurantSubtotal?: number | string | null;
};

export type Cart = {
  id?: string | null;
  status?: string;
  restaurantGroups: CartRestaurantGroup[];
  subtotal?: number | string | null;
  totalItems?: number;
  totalRestaurants?: number;
};

export type CheckoutPreviewItem = {
  dishId: string;
  dishName: string;
  quantity: number;
  unitPrice?: number | string | null;
  lineTotal?: number | string | null;
};

export type CheckoutPreviewGroup = {
  restaurantId: string;
  restaurantName: string;
  items: CheckoutPreviewItem[];
  itemTotal?: number | string | null;
  deliveryFee?: number | string | null;
  taxes?: number | string | null;
  grandTotal?: number | string | null;
};

export type CheckoutAddress = {
  id: string;
  label?: string | null;
  line1?: string | null;
  line2?: string | null;
  city?: string | null;
  state?: string | null;
  postalCode?: string | null;
  contactPhone?: string | null;
  isDefault?: boolean | null;
};

export type CheckoutPreview = {
  cartId?: string;
  addressId?: string;
  address?: CheckoutAddress | null;
  restaurantGroups: CheckoutPreviewGroup[];
  itemTotal?: number | string | null;
  deliveryFee?: number | string | null;
  taxes?: number | string | null;
  grandTotal?: number | string | null;
  currency?: string | null;
  confirmationRequired?: boolean;
  confirmationId?: string;
  confirmationExpiresAt?: string | null;
};

export type OrderStatus = {
  orderId: string;
  status?: string;
  total?: number | string | null;
  currency?: string | null;
  createdAt?: string | null;
  items?: Array<{ name: string; quantity: number; price?: number | string | null }>;
};

export type OrderStatusHistoryEntry = {
  fromStatus?: string | null;
  toStatus: string;
  actorType?: string | null;
  note?: string | null;
  changedAt?: string | null;
};

export type OrderTracking = {
  orderId: string;
  status: string;
  restaurantName?: string | null;
  statusHistory?: OrderStatusHistoryEntry[];
};
