import type { ReactNode } from "react";
import type { FailureRecord } from "../bridge/protocol";
import { useApp } from "../context";
import { featureTitle } from "./Features";
import { TextDialog } from "./TextDialog";

/** One failure in full. Clearing it unlocks what failed. */
export function FailureDialog({ record: r, onClose, children }: { record: FailureRecord; onClose(): void; children?: ReactNode }) {
  const { store, t } = useApp();
  return (
    <TextDialog
      title={featureTitle(r.ownerId, t)} onClose={onClose}
      text={`${r.phase} ${r.process}\nWeChat ${r.hostVersion}\n${new Date(r.timestamp).toLocaleString()}\n\n${r.stackTrace}`}
      action={{ text: t("web_clear"), tone: "accent", run: () => void store.clearFailures({ ownerType: r.ownerType, ownerId: r.ownerId }) }}
    >
      {children}
    </TextDialog>
  );
}
