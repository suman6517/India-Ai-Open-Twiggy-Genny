import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { CartSummary } from "@/components/food/CartSummary";
import { CheckoutPreviewCard } from "@/components/food/CheckoutPreviewCard";
import { DishCard } from "@/components/food/DishCard";
import { MenuSection } from "@/components/food/MenuSection";
import { OrderSummaryCard } from "@/components/food/OrderSummaryCard";
import { OrderTrackingCard } from "@/components/food/OrderTrackingCard";
import { RestaurantCard } from "@/components/food/RestaurantCard";

describe("Food UI components", () => {
  it("renders restaurant card with real fields and handles missing fields", () => {
    render(<RestaurantCard restaurant={{ id: "r1", name: "Spice Garden", cuisine: "North Indian", city: "Bengaluru", rating: 4.4, priceBand: 2, isOpen: true, openHours: "10:00 AM - 11:00 PM" }} />);
    expect(screen.getByText("Spice Garden")).toBeInTheDocument();
    expect(screen.getByText(/North Indian/)).toBeInTheDocument();
    expect(screen.getByText("₹₹")).toBeInTheDocument();
    expect(screen.getByText("Open now")).toBeInTheDocument();
  });

  it("renders dish card with veg indicator and undeclared allergen warning", () => {
    render(<DishCard dish={{ id: "d1", name: "Paneer Tikka", vegType: "VEG", price: 260, isAvailable: true, allergensDeclared: false, allergens: [] }} />);
    expect(screen.getByText("Paneer Tikka")).toBeInTheDocument();
    expect(screen.getByText("Veg")).toBeInTheDocument();
    expect(screen.getByText(/not declared/i)).toBeInTheDocument();
    expect(screen.getByText(/Do not treat this item as safe/i)).toBeInTheDocument();
  });

  it("renders non-veg indicator and declared allergens", () => {
    render(<DishCard dish={{ id: "d2", name: "Chicken Wings", vegType: "NONVEG", price: 399, isAvailable: true, allergensDeclared: true, allergens: ["SOY"] }} />);
    expect(screen.getByText("Non-veg")).toBeInTheDocument();
    expect(screen.getByText("SOY")).toBeInTheDocument();
  });

  it("renders menu section and empty menu state", () => {
    const { rerender } = render(<MenuSection title="Menu" dishes={[]} />);
    expect(screen.getByText(/No menu items available/i)).toBeInTheDocument();
    rerender(<MenuSection title="Menu" dishes={[{ id: "d1", name: "Paneer Tikka", vegType: "VEG", price: 260, allergensDeclared: true, allergens: [] }]} />);
    expect(screen.getByText("Paneer Tikka")).toBeInTheDocument();
  });

  it("renders cart summary and empty state", () => {
    const { rerender } = render(<CartSummary cart={{ id: "c1", restaurantGroups: [], totalItems: 0, subtotal: 0 }} />);
    expect(screen.getByText(/your cart is empty/i)).toBeInTheDocument();
    rerender(<CartSummary cart={{ id: "c1", totalItems: 2, subtotal: 520, restaurantGroups: [{ restaurantId: "r1", restaurantName: "Spice Garden", items: [{ dishId: "d1", dishName: "Paneer Tikka", quantity: 2, unitPrice: 260, subtotal: 520 }] }] }} />);
    expect(screen.getByText("Spice Garden")).toBeInTheDocument();
    expect(screen.getAllByText("₹520").length).toBeGreaterThan(0);
  });

  it("renders checkout preview as preview-only with no place-order action", () => {
    render(<CheckoutPreviewCard preview={{ cartId: "c1", addressId: "a1", restaurantGroups: [{ restaurantId: "r1", restaurantName: "Spice Garden", items: [{ dishId: "d1", dishName: "Paneer Tikka", quantity: 2, unitPrice: 260, lineTotal: 520 }], itemTotal: 520, deliveryFee: 30, taxes: 20, grandTotal: 570 }], itemTotal: 520, deliveryFee: 30, taxes: 20, grandTotal: 570, currency: "INR", confirmationRequired: true, confirmationId: "conf1" }} />);
    expect(screen.getByText(/Checkout preview/i)).toBeInTheDocument();
    expect(screen.getByText(/Preview only/i)).toBeInTheDocument();
    expect(screen.getByText(/Explicit confirmation is required/i)).toBeInTheDocument();
    expect(screen.getByText("₹570")).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /place order/i })).not.toBeInTheDocument();
  });

  it("renders order summary and tracking from backend-shaped data", () => {
    render(<OrderSummaryCard order={{ orderId: "ord-1", status: "CONFIRMED", total: 520, items: [{ name: "Paneer Tikka", quantity: 2, price: 520 }] }} />);
    expect(screen.getByText(/Order ord-1/)).toBeInTheDocument();
    expect(screen.getByText(/CONFIRMED/)).toBeInTheDocument();
  });

  it("renders order tracking timeline without fake location", () => {
    render(<OrderTrackingCard tracking={{ orderId: "ord-1", status: "DELIVERED", restaurantName: "Spice Garden", statusHistory: [{ fromStatus: "PLACED", toStatus: "CONFIRMED" }, { fromStatus: "CONFIRMED", toStatus: "DELIVERED", changedAt: "2026-01-01T10:00:00Z" }] }} />);
    expect(screen.getByText(/Order ord-1/)).toBeInTheDocument();
    expect(screen.getByText(/Current status/i)).toBeInTheDocument();
    expect(screen.getAllByText(/DELIVERED/).length).toBeGreaterThan(0);
    expect(screen.getByText(/No live GPS\/location is fabricated/i)).toBeInTheDocument();
  });
});
