import { render, screen } from "@testing-library/react";
import { describe, expect, it } from "vitest";
import { ChatRichContent } from "@/components/chat/ChatRichContent";
import { normalizeStructuredBlocks } from "@/lib/types/chat-content";

describe("ChatRichContent", () => {
  it("renders supported structured blocks (restaurants/menu/cart/checkout/order/tracking)", () => {
    render(
      <ChatRichContent
        blocks={[
          { type: "restaurants", restaurants: [{ id: "r1", name: "Spice Garden", cuisine: "Indian", city: "Bengaluru", rating: 4.4, priceBand: 2, isOpen: true }] },
          { type: "menu", restaurantName: "Spice Garden", dishes: [{ id: "d1", name: "Paneer Tikka", vegType: "VEG", price: 260, allergensDeclared: true, allergens: [] }] },
          { type: "cart", cart: { id: "c1", totalItems: 1, subtotal: 260, restaurantGroups: [{ restaurantId: "r1", restaurantName: "Spice Garden", items: [{ dishId: "d1", dishName: "Paneer Tikka", quantity: 1, unitPrice: 260, subtotal: 260 }] }] } },
          { type: "checkout_preview", preview: { cartId: "c1", addressId: "a1", restaurantGroups: [{ restaurantId: "r1", restaurantName: "Spice Garden", items: [{ dishId: "d1", dishName: "Paneer Tikka", quantity: 1, lineTotal: 260 }] }], grandTotal: 260, confirmationRequired: true } },
          { type: "order_summary", order: { orderId: "ord-1", status: "CONFIRMED", total: 260 } },
          { type: "order_tracking", tracking: { orderId: "ord-1", status: "DELIVERED", statusHistory: [{ fromStatus: "CONFIRMED", toStatus: "DELIVERED" }] } },
        ]}
      />,
    );

    expect(screen.getAllByText("Spice Garden").length).toBeGreaterThan(0);
    expect(screen.getAllByText("Paneer Tikka").length).toBeGreaterThan(0);
    expect(screen.getByText(/Your cart/i)).toBeInTheDocument();
    expect(screen.getByText(/Checkout preview/i)).toBeInTheDocument();
    expect(screen.getAllByText(/Order ord-1/).length).toBeGreaterThan(0);
    expect(screen.getByText(/Order tracking/i)).toBeInTheDocument();
  });

  it("renders nothing for empty/unknown/invalid blocks (markdown fallback remains in chat)", () => {
    const { container } = render(<ChatRichContent blocks={[{ type: "unknown", foo: "bar" }, { nope: true }, null]} />);
    expect(container).toBeEmptyDOMElement();
  });

  it("drops invalid blocks but renders valid ones", () => {
    render(
      <ChatRichContent
        blocks={[
          { type: "restaurants", restaurants: [{ id: "r1", name: "Ok Place" }, { bad: true }] },
          { type: "menu", dishes: "oops" },
          { type: "order_summary", order: { missing: "orderId" } },
        ]}
      />,
    );
    expect(screen.getByText("Ok Place")).toBeInTheDocument();
    expect(screen.queryByText(/Order summary/i)).not.toBeInTheDocument();
  });

  it("normalizer ignores non-arrays and unknown types safely", () => {
    expect(normalizeStructuredBlocks(null)).toEqual([]);
    expect(normalizeStructuredBlocks({})).toEqual([]);
    expect(normalizeStructuredBlocks([{ type: "restaurants", restaurants: [{ id: "r1", name: "A" }] }, { type: "mystery" }])).toHaveLength(1);
  });

  it("renders empty addresses state from a valid empty addresses block", () => {
    render(<ChatRichContent blocks={[{ type: "addresses", addresses: [] }]} />);
    expect(screen.getByText(/No saved addresses/i)).toBeInTheDocument();
    expect(screen.getByText(/^Saved addresses$/i)).toBeInTheDocument();
  });

  it("renders deleted address as read-only confirmation without action buttons", () => {
    render(<ChatRichContent blocks={[{ type: "address_details", address: { id: "addr-1" }, deleted: true }]} />);
    expect(screen.getByText(/Address deleted/i)).toBeInTheDocument();
    expect(screen.getByText(/Address addr-1 was deleted/i)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /delete/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /set default/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /use for this order/i })).not.toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /edit/i })).not.toBeInTheDocument();
  });

  it("renders non-deleted address_details with actions when composer is available", () => {
    render(<ChatRichContent blocks={[{ type: "address_details", address: { id: "addr-2", label: "HOME", line1: "12 MG Road", city: "Bengaluru", isDefault: false } }]} onComposeInstruction={() => {}} />);
    expect(screen.getByText(/12 MG Road/)).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /use for this order/i })).toBeInTheDocument();
    expect(screen.getByRole("button", { name: /delete/i })).toBeInTheDocument();
  });
});
