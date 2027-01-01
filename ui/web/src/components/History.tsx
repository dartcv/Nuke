import { useEffect, useState } from "react";
import type { HistoryEntry } from "../bridge/protocol";
import { useApp } from "../context";
import { Dialog, Group, Pill, Row, type Tone } from "../nukeui";
import { describe } from "../state";

const LOOKS: Record<HistoryEntry["outcome"], { tone: Tone; key: "web_records_done" | "web_records_failed" | "web_records_unknown" }> = {
  DONE: { tone: "success", key: "web_records_done" },
  FAILED: { tone: "danger", key: "web_records_failed" },
  UNKNOWN: { tone: "warning", key: "web_records_unknown" },
};

/** What a feature did on its own, newest first. */
export function HistoryDialog({ featureId, onClose }: { featureId: string; onClose(): void }) {
  const { store, t } = useApp();
  const [entries, setEntries] = useState<HistoryEntry[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const load = () => {
    setError(null);
    store.loadHistory(featureId).then(setEntries, (e: unknown) => setError(describe(e)));
  };
  useEffect(load, [store, featureId]);
  return (
    <Dialog title={t("web_records_title")} onClose={onClose} actions={[{ text: t("web_close") }]}>
      <Group>
        {error !== null && <Row title={t("web_load_failed")} subtitle={error} onClick={load} />}
        {entries?.length === 0 && <Row title={t("web_records_empty")} />}
        {entries?.map((e) => (
          <Row
            key={e.id} title={e.title} subtitle={[new Date(e.time).toLocaleString(), e.detail].filter(Boolean).join("\n")}
            tail={<Pill tone={LOOKS[e.outcome].tone}>{t(LOOKS[e.outcome].key)}</Pill>}
          />
        ))}
      </Group>
    </Dialog>
  );
}
