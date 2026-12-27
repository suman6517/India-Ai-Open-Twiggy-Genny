import { Button } from "@/components/ui/button";
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from "@/components/ui/card";

type Props = {
  open: boolean;
  title: string;
  description: string;
  instructionPreview: string;
  confirmLabel?: string;
  onConfirm: () => void;
  onCancel: () => void;
};

export function AddressConfirmationDialog({ open, title, description, instructionPreview, confirmLabel = "Continue in chat", onConfirm, onCancel }: Props) {
  if (!open) return null;
  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/30 p-4" role="dialog" aria-modal="true" aria-label={title}>
      <Card className="w-full max-w-lg border-border/70 bg-white shadow-xl">
        <CardHeader>
          <CardTitle className="text-base">{title}</CardTitle>
          <CardDescription>{description}</CardDescription>
        </CardHeader>
        <CardContent className="space-y-4">
          <div className="rounded-xl border border-border/70 bg-[#FCFAFF] p-3">
            <p className="text-[11px] font-medium uppercase tracking-wide text-muted-foreground">Instruction to Genie</p>
            <p className="mt-1 text-sm text-foreground whitespace-pre-wrap">{instructionPreview}</p>
          </div>
          <p className="text-xs text-muted-foreground">This adds the instruction to the chat composer. You still need to send it, and Genie will ask for explicit confirmation before making any address change. You can reply “no” to cancel.</p>
          <div className="flex flex-wrap gap-2">
            <Button type="button" className="bg-[#7C3AED] hover:bg-[#6D28D9]" onClick={onConfirm}>{confirmLabel}</Button>
            <Button type="button" variant="outline" onClick={onCancel}>Cancel</Button>
          </div>
        </CardContent>
      </Card>
    </div>
  );
}
