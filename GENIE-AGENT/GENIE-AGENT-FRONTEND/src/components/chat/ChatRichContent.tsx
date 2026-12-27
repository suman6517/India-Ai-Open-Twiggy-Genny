import { CartSummary } from "@/components/food/CartSummary";
import { CheckoutPreviewCard } from "@/components/food/CheckoutPreviewCard";
import { MenuSection } from "@/components/food/MenuSection";
import { OrderSummaryCard } from "@/components/food/OrderSummaryCard";
import { OrderTrackingCard } from "@/components/food/OrderTrackingCard";
import { RestaurantCard } from "@/components/food/RestaurantCard";
import { AddressCard } from "@/components/address/AddressCard";
import { AddressManagementPanel } from "@/components/address/AddressManagementPanel";
import { normalizeStructuredBlocks } from "@/lib/types/chat-content";

type Props = {
  blocks: unknown;
  onComposeInstruction?: (instruction: string) => void;
  onSubmitInstruction?: (instruction: string) => void;
  token?: string | null;
};

export function ChatRichContent({ blocks, onComposeInstruction, onSubmitInstruction, token }: Props) {
  const safeBlocks = normalizeStructuredBlocks(blocks);
  if (safeBlocks.length === 0) return null;

  return (
    <div className="mt-3 space-y-3">
      {safeBlocks.map((block, index) => {
        const key = `${block.type}-${index}`;
        switch (block.type) {
          case "restaurants":
            return (
              <div key={key} className="grid gap-3 sm:grid-cols-2">
                {block.restaurants.map((r) => <RestaurantCard key={r.id} restaurant={r} />)}
              </div>
            );
          case "restaurant_details":
            return <RestaurantCard key={key} restaurant={block.restaurant} />;
          case "menu":
            return <MenuSection key={key} title={block.restaurantName ? `Menu · ${block.restaurantName}` : "Menu"} dishes={block.dishes} onSubmitInstruction={onSubmitInstruction} />;
          case "cart":
            return <CartSummary key={key} cart={block.cart} onComposeInstruction={onComposeInstruction} onSubmitInstruction={onSubmitInstruction} token={token} />;
          case "checkout_preview":
            return <CheckoutPreviewCard key={key} preview={block.preview} />;
          case "order_summary":
            return <OrderSummaryCard key={key} order={block.order} />;
          case "order_tracking":
            return <OrderTrackingCard key={key} tracking={block.tracking} />;
          case "addresses":
            return (
              <AddressManagementPanel
                key={key}
                addresses={block.addresses}
                onComposeInstruction={onComposeInstruction ?? (() => {})}
                onSubmitInstruction={onSubmitInstruction}
              />
            );
          case "address_details":
            if (block.deleted) {
              return (
                <div key={key} className="rounded-xl border border-[#FECACA] bg-[#FEF2F2] px-3 py-3 text-sm text-[#991B1B]" role="status">
                  <p className="font-medium">Address deleted</p>
                  <p className="mt-1 text-xs text-[#B42318]">Address {block.address.id} was deleted. No further actions are available for this address.</p>
                </div>
              );
            }
            return (
              <AddressCard
                key={key}
                address={block.address}
                onSelectForCheckout={(onSubmitInstruction ?? onComposeInstruction) ? (a) => (onSubmitInstruction ?? onComposeInstruction)!(`Use address ${a.id} for checkout preview.`) : undefined}
                onSetDefault={(onSubmitInstruction ?? onComposeInstruction) ? (a) => (onSubmitInstruction ?? onComposeInstruction)!(`Please set address ${a.id} as my default address.`) : undefined}
                onDelete={onComposeInstruction ? (a) => onComposeInstruction(`Please delete address ${a.id}.`) : undefined}
              />
            );
          default:
            return null;
        }
      })}
    </div>
  );
}
