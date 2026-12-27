import { fireEvent, render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { MenuSection } from "./MenuSection";

const dishes = [
  { id: "D2053", name: "Veg Manchurian", restaurantId: "R083", price: 160, isAvailable: true, allergensDeclared: true, allergens: [] },
  { id: "D2072", name: "Veg Manchurian (Combo)", restaurantId: "R083", price: 180, isAvailable: true, allergensDeclared: true, allergens: [] },
  { id: "D2059", name: "Veg Hakka Noodles", restaurantId: "R083", price: 150, isAvailable: false, allergensDeclared: true, allergens: [] },
];

const duplicateNameDishes = [
  { id: "D2059", name: "Veg Hakka Noodles (Combo)", restaurantId: "R083", price: 150, isAvailable: true, allergensDeclared: true, allergens: [] },
  { id: "D2060", name: "Veg Hakka Noodles (Combo)", restaurantId: "R083", price: 155, isAvailable: true, allergensDeclared: true, allergens: [] },
];

describe("MenuSection", () => {
  it("allows selecting multiple dishes and submits exact IDs/quantities", async () => {
    const onSubmitInstruction = vi.fn();
    const user = userEvent.setup();
    render(<MenuSection title="Menu" dishes={dishes} onSubmitInstruction={onSubmitInstruction} />);

    await user.click(screen.getByLabelText("Select Veg Manchurian"));
    await user.click(screen.getByLabelText("Select Veg Manchurian (Combo)"));
    expect(screen.getByLabelText("Select Veg Hakka Noodles")).toBeDisabled();

    const qty = screen.getByLabelText("Quantity for Veg Manchurian") as HTMLInputElement;
    fireEvent.change(qty, { target: { value: "2" } });

    await user.click(screen.getByRole("button", { name: "Add selected dishes to cart" }));

    expect(onSubmitInstruction).toHaveBeenCalledTimes(1);
    const msg = onSubmitInstruction.mock.calls[0][0] as string;
    expect(msg).toContain("dish_id=D2053");
    expect(msg).toContain("dish_id=D2072");
    expect(msg).toContain("restaurant_id=R083");
    expect(msg).toMatch(/Veg Manchurian \(dish_id=D2053 restaurant_id=R083\) x2/);
  });

  it("shows duplicate variant warning and keeps distinct IDs selectable", async () => {
    const user = userEvent.setup();
    render(<MenuSection dishes={duplicateNameDishes} onSubmitInstruction={vi.fn()} />);
    expect(screen.getAllByText(/Variant: choose exact item/i).length).toBeGreaterThan(0);
    const checkboxes = screen.getAllByLabelText("Select Veg Hakka Noodles (Combo)");
    await user.click(checkboxes[1]);
    expect(checkboxes[1]).toBeChecked();
    expect(checkboxes[0]).not.toBeChecked();
  });

  it("prevents submit when nothing selected", async () => {
    const onSubmitInstruction = vi.fn();
    render(<MenuSection dishes={dishes} onSubmitInstruction={onSubmitInstruction} />);
    expect(screen.getByRole("button", { name: "Add selected dishes to cart" })).toBeDisabled();
    expect(onSubmitInstruction).not.toHaveBeenCalled();
  });
});
