import { useEffect, useState } from "react";
import type { FailureRecord, LockReason } from "../bridge/protocol";
import { FailureDialog } from "../components/Failure";
import { featureState, featureTitle } from "../components/Features";
import { Restart } from "../components/Restart";
import { reasonText, TextDialog } from "../components/TextDialog";
import { useApp } from "../context";
import type { Translate } from "../i18n/i18n";
import { Badge, Code, Dialog, Empty, Group, Mark, NavRow, type Open, Page, Pages, Pill, Row } from "../nukeui";
import type { AppState } from "../state";
import { Device } from "./Device";

type Shown = { report: string } | { failure: FailureRecord } | { id: string; reasons: LockReason[] } | "clear" | "restart" | null;

export const Diagnostics = ({ back }: { back(): void }) => (
  <Pages home={(open) => <Main back={back} open={open} />}>{(_, close) => <Device back={close} />}</Pages>
);

function Main({ back, open }: { back(): void; open: Open }) {
  const { state, store, t } = useApp();
  const [shown, show] = useState<Shown>(null);
  useEffect(() => void store.refreshDiagnostics(), [store]);
  const d = state.diagnostics;
  const failures = d?.failures ?? [];
  const close = () => show(null);
  const report = async () => {
    const text = await store.report();
    if (text !== null) show({ report: text });
  };
  const waiting = state.features?.filter((f) => f.restartRequired).length ?? 0;
  const missing = state.capabilities?.filter((c) => !c.available) ?? [];
  return (
    <Page title={t("web_tab_diagnostics")} back={back} backLabel={t("web_back")}>
      <Group title={t("web_actions")} lines={64}>
        <NavRow title={t("web_restart")} subtitle={waiting > 0 && t("web_restart_pending", waiting)} icon={<Badge icon="power" />} onClick={() => show("restart")} />
        <NavRow title={t("web_report")} subtitle={t("web_report_desc")} icon={<Badge icon="report" />} onClick={() => void report()} />
        <NavRow title={t("web_device")} subtitle={t("web_device_desc")} icon={<Badge icon="system" />} onClick={() => open("device")} />
        {failures.length > 1 && <Row title={t("web_failures_clear_all")} icon={<Badge icon="bug" />} onClick={() => void store.clearFailures(null)} />}
        <Row title={t("web_clear_data")} subtitle={t("web_clear_data_desc")} icon={<Badge icon="trash" tone="danger" />} onClick={() => show("clear")} />
      </Group>
      <Summary state={state} t={t} />
      {!d ? <Empty title={t("web_load_failed")} /> : failures.length === 0 ? <Empty title={t("web_failures_empty")} /> : (
        <Group title={t("web_failures")} lines={64}>
          {[...failures].reverse().map((r) => (
            <NavRow
              key={`${r.ownerType}:${r.ownerId}`} title={featureTitle(r.ownerId, t)} subtitle={new Date(r.timestamp).toLocaleString()} icon={<Mark tone="danger" />}
              more={<Code>{r.phase} {r.errorClass.split(".").pop()}</Code>} onClick={() => show({ failure: r })}
            />
          ))}
        </Group>
      )}
      {state.queries && state.queries.failed.length > 0 && (
        <Group title={t("web_queries")} lines={64}>
          {state.queries.failed.map((f) => <NavRow key={f.id} title={f.id} subtitle={f.status} icon={<Mark tone="danger" />} onClick={() => show(f)} />)}
        </Group>
      )}
      {missing.length > 0 && (
        <Group title={t("web_capabilities")} lines={64}>
          <p className="nk-hint note">{t("web_capabilities_desc", state.capabilities!.length - missing.length, state.capabilities!.length)}</p>
          {missing.map((c) => (
            <NavRow key={c.id} title={c.id} subtitle={c.pending && t("web_lock_pending")} icon={<Mark tone={c.pending ? "warning" : "danger"} />} onClick={() => show(c)} />
          ))}
        </Group>
      )}
      {shown === "restart" ? <Restart onClose={close} /> : shown === "clear" ? (
        <Dialog
          title={t("web_clear_data")} onClose={close}
          actions={[{ text: t("web_cancel") }, { text: t("web_clear"), tone: "danger", run: () => store.clearData() }]}
        >
          <p className="nk-say">{t("web_clear_data_confirm")}</p>
        </Dialog>
      ) : shown && ("report" in shown ? <TextDialog title={t("web_report")} text={shown.report} action={{ text: t("web_report_export"), tone: "accent", run: () => store.exportReport() }} onClose={close} />
        : "failure" in shown ? <FailureDialog record={shown.failure} onClose={close} />
        : <TextDialog title={shown.id} text={reasonText(shown.reasons)} onClose={close} />)}
    </Page>
  );
}

function Summary({ state, t }: { state: AppState; t: Translate }) {
  if (!state.features?.length) return null;
  const tones = state.features.map((f) => featureState(f, t)?.tone);
  const count = (tone: string) => tones.filter((it) => it === tone).length;
  const locked = count("danger");
  const waiting = count("warning");
  return (
    <Group title={t("web_summary")}>
      <div className="nk-pills">
        <Pill tone="success">{t("web_count_normal", tones.length - locked - waiting)}</Pill>
        <Pill tone="warning">{t("web_count_waiting", waiting)}</Pill>
        <Pill tone="danger">{t("web_count_locked", locked)}</Pill>
      </div>
    </Group>
  );
}
