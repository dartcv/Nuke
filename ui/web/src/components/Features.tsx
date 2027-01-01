import { useState } from "react";
import { type Feature, isLocked } from "../bridge/protocol";
import { useApp } from "../context";
import type { Translate } from "../i18n/i18n";
import { Chevron, Code, Dialog, Group, Mark, Pill, Row, Switch, SwitchRow, type Tone } from "../nukeui";
import { FailureDialog } from "./Failure";
import { OptionsDialog } from "./Options";
import { reasonText } from "./TextDialog";

export const categoryTitle = (category: string, t: Translate) => t.find(`category_${category}`) ?? category;
export const featureTitle = (id: string, t: Translate) => t.find(`feature_${id.replace(/\./g, "_")}_title`) ?? id;
export const featureDesc = (id: string, t: Translate) => t.find(`feature_${id.replace(/\./g, "_")}_desc`);

/** What keeps a feature from simply running or being off. */
export function featureState(f: Feature, t: Translate): { tone: Tone; text: string } | null {
  if (isLocked(f.status)) return { tone: "danger", text: t("web_status_locked") };
  if (f.status === "PENDING") return { tone: "warning", text: t("web_lock_pending") };
  if (f.status === "SAFE_MODE") return { tone: "warning", text: t("web_lock_safe_mode") };
  if (f.restartRequired) return { tone: "warning", text: t("web_feature_restart") };
  if (f.status === "NOT_IN_PROCESS") return { tone: "text-2", text: t("web_feature_other_process") };
  return null;
}

/** The features as a group, with the dialogs that their rows open. */
export function FeatureGroup({ title, features }: { title: string; features: Feature[] }) {
  const { t } = useApp();
  // As it was when it was opened: clearing its failure must not turn one dialog into another.
  const [opened, setOpened] = useState<Feature | null>(null);
  const close = () => setOpened(null);
  return (
    <>
      <Group title={title} lines={14}>{features.map((f) => <FeatureRow key={f.id} feature={f} onOpen={() => setOpened(f)} />)}</Group>
      {opened && (isLocked(opened.status) ? <LockDialog feature={opened} onClose={close} />
        : <OptionsDialog feature={opened} title={featureTitle(opened.id, t)} onClose={close} />)}
    </>
  );
}

function FeatureRow({ feature: f, onOpen }: { feature: Feature; onOpen(): void }) {
  const { state, store, t } = useApp();
  const title = featureTitle(f.id, t);
  const locked = isLocked(f.status);
  const now = featureState(f, t);
  const change = (on: boolean) => store.setEnabled(f.id, on);
  const row = {
    title, subtitle: featureDesc(f.id, t),
    more: (now || state.settings?.developerMode) && <>{state.settings?.developerMode && <Code>{f.id}</Code>}{now && <Pill tone={now.tone}>{now.text}</Pill>}</>,
  };
  if (!locked && f.options.length === 0) return <SwitchRow {...row} on={f.enabled} onChange={change} />;
  return (
    <Row
      {...row} icon={locked && <Mark tone="danger" />} tail={<span className="nk-tail"><Chevron /></span>} onClick={onOpen}
      // What cannot run cannot be switched on, but it can always be switched off.
      aside={<Switch label={title} on={f.enabled} disabled={locked && !f.enabled} onChange={change} />}
    />
  );
}

/** Why a feature is locked, down to the root of the problem. */
function LockDialog({ feature: f, onClose }: { feature: Feature; onClose(): void }) {
  const { state, t } = useApp();
  const [failure] = useState(() => state.diagnostics?.failures.find((r) => r.ownerId === f.id));
  const say = <p className="nk-say">{t(f.status === "LOCKED_FAILURE" ? "web_lock_failure" : f.status === "LOCKED_DEPENDENCY" ? "web_lock_dependency" : "web_lock_query")}</p>;
  if (failure) return <FailureDialog record={failure} onClose={onClose}>{say}</FailureDialog>;
  return (
    <Dialog title={featureTitle(f.id, t)} onClose={onClose} actions={[{ text: t("web_close") }]}>
      {say}
      {f.reasons.length > 0 && <pre className="nk-code">{reasonText(f.reasons)}</pre>}
    </Dialog>
  );
}
