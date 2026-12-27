import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { InteractionRenderer } from "./InteractionRenderer";

describe("InteractionRenderer", () => {
  it("renders single select and submits structured interaction_response", async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(
      <InteractionRenderer
        interaction={{ interaction_id: "i1", kind: "single_select", prompt: "Choose a city", options: [{ id: "c1", label: "Bengaluru", value: "Bengaluru" }] }}
        onSubmit={onSubmit}
      />,
    );
    await user.click(screen.getByRole("button", { name: /Bengaluru/i }));
    expect(onSubmit).toHaveBeenCalledWith({
      message: "Bengaluru",
      interaction_response: { interaction_id: "i1", selected_option_id: "c1" },
    });
  });

  it("submits multi-select with selected_option_ids", async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(
      <InteractionRenderer
        interaction={{ interaction_id: "i2", kind: "multi_select", prompt: "Pick", options: [{ id: "a", label: "Nuts" }, { id: "b", label: "Dairy" }] }}
        onSubmit={onSubmit}
      />,
    );
    await user.click(screen.getByRole("button", { name: "Nuts" }));
    await user.click(screen.getByRole("button", { name: "Dairy" }));
    await user.click(screen.getByRole("button", { name: /confirm selection/i }));
    expect(onSubmit).toHaveBeenCalledWith({
      message: "Nuts, Dairy",
      interaction_response: { interaction_id: "i2", selected_option_ids: ["a", "b"] },
    });
  });

  it("submits form with form_values", async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(
      <InteractionRenderer
        interaction={{ interaction_id: "i3", kind: "form", prompt: "Enter address", fields: [
          { name: "line1", label: "Address line 1", type: "text", required: true },
          { name: "city", label: "City", type: "text", required: true },
        ] }}
        onSubmit={onSubmit}
      />,
    );
    await user.click(screen.getByRole("button", { name: /submit details/i }));
    expect(await screen.findByText(/Address line 1 is required/i)).toBeInTheDocument();
    await user.type(screen.getByLabelText(/Address line 1/i), "12 MG Road");
    await user.type(screen.getByLabelText(/City/i), "Bengaluru");
    await user.click(screen.getByRole("button", { name: /submit details/i }));
    expect(onSubmit).toHaveBeenCalledWith({
      message: "line1: 12 MG Road\ncity: Bengaluru",
      interaction_response: { interaction_id: "i3", form_values: { line1: "12 MG Road", city: "Bengaluru" } },
    });
  });

  it("submits quantity", async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(<InteractionRenderer interaction={{ interaction_id: "i4", kind: "quantity_select", prompt: "How many?", context: { quantity: 2 } }} onSubmit={onSubmit} />);
    await user.click(screen.getByRole("button", { name: /increase quantity/i }));
    await user.click(screen.getByRole("button", { name: /confirm quantity/i }));
    expect(onSubmit).toHaveBeenCalledWith({ message: "Quantity: 3", interaction_response: { interaction_id: "i4", quantity: 3 } });
  });

  it("submits confirmation using option id when present", async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(<InteractionRenderer interaction={{ interaction_id: "i5", kind: "confirmation", prompt: "Confirm?", options: [{ id: "yes", label: "Yes" }, { id: "no", label: "No" }] }} onSubmit={onSubmit} />);
    await user.click(screen.getByRole("button", { name: /yes, confirm/i }));
    expect(onSubmit).toHaveBeenCalledWith({ message: "Yes", interaction_response: { interaction_id: "i5", selected_option_id: "yes" } });
  });

  it("disables expired interaction", () => {
    const onSubmit = vi.fn();
    render(<InteractionRenderer interaction={{ interaction_id: "i6", kind: "single_select", prompt: "Pick one", expires_at: "2000-01-01T00:00:00Z", options: [{ id: "1", label: "One" }] }} onSubmit={onSubmit} />);
    expect(screen.getAllByText(/Expired/i).length).toBeGreaterThan(0);
    expect(screen.getByRole("button", { name: "One" })).toBeDisabled();
  });

  it("disables when submitted", () => {
    render(<InteractionRenderer submitted interaction={{ interaction_id: "i7", kind: "single_select", prompt: "Pick one", options: [{ id: "1", label: "One" }] }} onSubmit={vi.fn()} />);
    expect(screen.getByRole("button", { name: "One" })).toBeDisabled();
    expect(screen.getByText(/Submitted/i)).toBeInTheDocument();
  });
});
