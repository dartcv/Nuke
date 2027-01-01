import type { ReactNode } from "react";
import type { LockReason } from "../bridge/protocol";
import { useApp } from "../context";
import { type Action, Dialog } from "../nukeui";
import { copy } from "./copy";

export const reasonText = (reasons: LockReason[]) => reasons.map((r) => `${r.kind} ${r.subjectId}\n  ${r.detail ?? ""}`).join("\n");

/** Technical text with a copy button. `children` stands above the text. */
export function TextDialog({ title, text, action, keep, onClose, children }: {
  title: string; text: string; action?: Action; keep?: boolean; onClose(): void; children?: ReactNode;
}) {
  const { store, t } = useApp();
  const copyIt = () => {
    store.notify(copy(text) ? "web_copied" : "web_copy_failed");
    return false;
  };
  return (
    <Dialog
      title={title} onClose={onClose} keep={keep}
      actions={[{ text: t("web_close") }, { text: t("web_copy"), tone: action ? undefined : "accent", run: copyIt }, ...(action ? [action] : [])]}
    >
      {children}
      {text && <pre className="nk-code">{text}</pre>}
    </Dialog>
  );
}
