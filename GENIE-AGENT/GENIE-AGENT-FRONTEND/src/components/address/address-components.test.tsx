import { render, screen } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { describe, expect, it, vi } from "vitest";
import { AddressCard } from "./AddressCard";
import { AddressList } from "./AddressList";
import { AddressForm } from "./AddressForm";
import { AddressSelector } from "./AddressSelector";
import { AddressConfirmationDialog } from "./AddressConfirmationDialog";
import { AddressManagementPanel } from "./AddressManagementPanel";
import { normalizeStructuredBlocks } from "@/lib/types/chat-content";

const address = {
  id: "addr-1",
  label: "HOME",
  line1: "12 MG Road",
  line2: "Near Park",
  city: "Bengaluru",
  state: "Karnataka",
  postalCode: "560001",
  contactPhone: "9876543210",
  isDefault: true,
};

describe("address components", () => {
  it("renders address card with default badge and fields", () => {
    render(<AddressCard address={address} />);
    expect(screen.getByText("HOME")).toBeInTheDocument();
    expect(screen.getByText("Default")).toBeInTheDocument();
    expect(screen.getByText(/12 MG Road/)).toBeInTheDocument();
    expect(screen.getByText(/9876543210/)).toBeInTheDocument();
  });

  it("renders empty address list state", () => {
    render(<AddressList addresses={[]} />);
    expect(screen.getByText(/No saved addresses/i)).toBeInTheDocument();
  });

  it("calls action handlers from address card", async () => {
    const user = userEvent.setup();
    const onSelect = vi.fn();
    const onSetDefault = vi.fn();
    const onDelete = vi.fn();
    render(<AddressCard address={{ ...address, isDefault: false }} onSelectForCheckout={onSelect} onSetDefault={onSetDefault} onDelete={onDelete} />);
    await user.click(screen.getByRole("button", { name: /use for this order/i }));
    await user.click(screen.getByRole("button", { name: /set default/i }));
    await user.click(screen.getByRole("button", { name: /delete/i }));
    expect(onSelect).toHaveBeenCalled();
    expect(onSetDefault).toHaveBeenCalled();
    expect(onDelete).toHaveBeenCalled();
  });

  it("validates required address form fields", async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(<AddressForm mode="create" onSubmit={onSubmit} onCancel={() => {}} />);
    await user.click(screen.getByRole("button", { name: /ask genie to save address/i }));
    expect(await screen.findByText(/Address line 1 is required/i)).toBeInTheDocument();
    expect(screen.getByText(/City is required/i)).toBeInTheDocument();
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it("submits valid address form", async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();
    render(<AddressForm mode="create" onSubmit={onSubmit} onCancel={() => {}} />);
    await user.type(screen.getByLabelText(/Address line 1/i), "12 MG Road");
    await user.type(screen.getByLabelText(/^City/i), "Bengaluru");
    await user.type(screen.getByLabelText(/Postal code/i), "560001");
    await user.click(screen.getByRole("button", { name: /ask genie to save address/i }));
    expect(onSubmit).toHaveBeenCalled();
  });

  it("address selector selects without changing default semantics (callback only)", async () => {
    const user = userEvent.setup();
    const onSelect = vi.fn();
    render(<AddressSelector addresses={[address, { ...address, id: "addr-2", label: "WORK", isDefault: false, line1: "Office" }]} selectedAddressId="addr-2" onSelect={onSelect} />);
    expect(screen.getByText(/does not change your default address/i)).toBeInTheDocument();
    await user.click(screen.getAllByRole("button", { name: /use for this order|selected for checkout/i })[0]);
    expect(onSelect).toHaveBeenCalled();
  });

  it("confirmation dialog shows instruction and confirms/cancels", async () => {
    const user = userEvent.setup();
    const onConfirm = vi.fn();
    const onCancel = vi.fn();
    render(<AddressConfirmationDialog open title="Delete address" description="desc" instructionPreview="Please delete address addr-1." onConfirm={onConfirm} onCancel={onCancel} />);
    expect(screen.getByText(/Please delete address addr-1/)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /send to genie/i })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /continue in chat/i }));
    expect(onConfirm).toHaveBeenCalled();
    render(<AddressConfirmationDialog open title="X" description="d" instructionPreview="x" onConfirm={() => {}} onCancel={onCancel} />);
  });

  it("management panel composes instruction after explicit continue-in-chat action (does not send)", async () => {
    const user = userEvent.setup();
    const onCompose = vi.fn();
    render(<AddressManagementPanel addresses={[{ ...address, isDefault: false }]} onComposeInstruction={onCompose} />);
    await user.click(screen.getByRole("button", { name: /set default/i }));
    expect(screen.getByText(/Set default address/i)).toBeInTheDocument();
    expect(screen.queryByRole("button", { name: /send to genie/i })).not.toBeInTheDocument();
    await user.click(screen.getByRole("button", { name: /continue in chat/i }));
    expect(onCompose).toHaveBeenCalledWith("Please set address addr-1 as my default address.");
  });
});

describe("address structured block normalization", () => {
  it("normalizes addresses and address_details blocks", () => {
    const blocks = normalizeStructuredBlocks([
      { type: "addresses", addresses: [address] },
      { type: "address_details", address: { id: "addr-2", label: "WORK", city: "Delhi" } },
      { type: "address_details", address: { id: "addr-3" }, deleted: true },
      { type: "unknown", foo: "bar" },
    ]);
    expect(blocks).toHaveLength(3);
    expect(blocks[0]).toMatchObject({ type: "addresses" });
    expect(blocks[1]).toMatchObject({ type: "address_details", address: { id: "addr-2" } });
    expect(blocks[2]).toMatchObject({ type: "address_details", deleted: true });
  });

  it("normalizes empty addresses block (for empty-state rendering)", () => {
    const blocks = normalizeStructuredBlocks([{ type: "addresses", addresses: [] }]);
    expect(blocks).toEqual([{ type: "addresses", addresses: [] }]);
  });
});
