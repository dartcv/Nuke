import { useDeferredValue, useState } from "react";
import type { Feature } from "../bridge/protocol";
import { categoryTitle, featureDesc, FeatureGroup, featureTitle } from "../components/Features";
import { copy } from "../components/copy";
import { TextDialog } from "../components/TextDialog";
import { useApp } from "../context";
import {
  Badge, Dialog, Empty, Group, type IconName, NavRow, type Open, Page, ProfileCard, Row, SwitchRow, TextArea, TextField, useLayer, Version,
} from "../nukeui";

/** The categories in the order of the home page. One that is missing here comes last and looks like "other". */
const ICONS: Record<string, IconName> = {
  chat: "chat",
  message: "message",
  media: "media",
  home: "home",
  contacts: "contacts",
  moments: "moments",
  payment: "payment",
  miniapp: "miniapp",
  channels: "channels",
  calls: "calls",
  look: "palette",
  automation: "automation",
  other: "other",
};

/** Only the categories that have some of [features], in the order of the home page. */
export const byCategory = (features: Feature[]): [string, Feature[]][] =>
  [...new Set([...Object.keys(ICONS), ...features.map((f) => f.category)])]
    .map((c): [string, Feature[]] => [c, features.filter((f) => f.category === c)]).filter(([, some]) => some.length > 0);

export const LOADERS: Record<string, string> = { XPOSED82: "Xposed", LIBXPOSED102: "libxposed", ZYGISK: "Zygisk" };

export function Home({ open }: { open: Open }) {
  const { state, store, t } = useApp();
  const [query, setQuery] = useState("");
  // One letter may find nearly all features, and typing does not wait for their rows.
  const needle = useDeferredValue(query.trim().toLowerCase());
  useLayer(() => setQuery(""), needle !== "");
  const matches = (f: Feature) => [f.id, featureTitle(f.id, t), featureDesc(f.id, t) ?? ""].some((s) => s.toLowerCase().includes(needle));
  const found = needle ? (state.features ?? []).filter(matches) : [];
  return (
    <Page title={t("app_name")} back={store.close} backLabel={t("web_close")}>
      <TextField label={t("web_search")} placeholder={t("web_search")} icon="search" clear={t("web_clear")} value={query} onChange={setQuery} />
      {!needle ? <Sections open={open} />
        : found.length > 0 ? byCategory(found).map(([c, features]) => <FeatureGroup key={c} title={categoryTitle(c, t)} features={features} />)
        : <Empty title={t("web_search_empty_title")}>{t("web_search_empty", query.trim())}</Empty>}
      <Version>{t("web_version_text", state.info.version)}</Version>
    </Page>
  );
}

function Sections({ open }: { open: Open }) {
  const { state, store, t } = useApp();
  const [backup, setBackup] = useState(false);
  const { features, diagnostics: d } = state;
  const failures = d?.failures.length ?? 0;
  const waiting = features?.filter((f) => f.restartRequired).length ?? 0;
  return (
    <>
      <Profile onAvatarClick={() => open("device")} />
      {d && (
        <Group title={t("web_section_safety")}>
          <SwitchRow
            title={t("web_safe_mode")} subtitle={d.safeMode === d.safeModeNextStart ? t("web_safe_mode_desc") : t("web_feature_restart")}
            icon={<Badge icon="shield" />} on={d.safeModeNextStart} onChange={(on) => void store.setSafeMode(on)}
          />
        </Group>
      )}
      {!features ? <Group><Row title={t("web_load_failed")} subtitle={t("web_retry")} icon={<Badge icon="refresh" />} onClick={() => void store.reload()} /></Group>
        : features.length === 0 ? <Empty title={t("web_tab_features")}>{t("web_features_empty")}</Empty>
        : <Categories features={features} open={open} />}
      <Group title={t("web_section_general")} lines={64}>
        <NavRow
          title={t("web_tab_diagnostics")} subtitle={waiting > 0 && t("web_restart_pending", waiting)}
          icon={<Badge icon="bug" tone={failures ? "danger" : "accent"} />}
          status={failures > 0 ? <b style={{ color: "rgb(var(--danger))" }}>!{failures}</b> : undefined} onClick={() => open("diagnostics")}
        />
        <NavRow title={t("web_mcp")} icon={<Badge icon="plugs" />} onClick={() => open("mcp")} />
        {state.settings?.developerMode && <NavRow title={t("web_requests")} subtitle={t("web_requests_desc")} icon={<Badge icon="terminal" />} onClick={() => open("requests")} />}
        <NavRow title={t("web_tab_settings")} icon={<Badge icon="sliders" />} onClick={() => open("settings")} />
        <NavRow title={t("web_config")} icon={<Badge icon="share" />} onClick={() => setBackup(true)} />
        <NavRow title={t("web_about")} icon={<Badge icon="info" />} onClick={() => open("about")} />
      </Group>
      {backup && <Backup onClose={() => setBackup(false)} />}
    </>
  );
}

/** In place of a nick that WeChat does not know there is the app itself. */
function Profile({ onAvatarClick }: { onAvatarClick(): void }) {
  const { state, store, t } = useApp();
  const { account, info } = state;
  const face = { onAvatarClick, avatarLabel: t("web_device") };
  if (!account) return <ProfileCard {...face} name={t("app_name")} id={info.hostVersion ? `WeChat ${info.hostVersion}` : ""} />;
  if (!account.uid) return <ProfileCard {...face} name={t("app_name")} id={t("web_account_none")} />;
  const uid = account.uid;
  return <ProfileCard {...face} name={account.nick ?? t("app_name")} id={uid} avatar={account.avatar} onIdClick={() => store.notify(copy(uid) ? "web_copied" : "web_copy_failed")} />;
}

function Categories({ features, open }: { features: Feature[]; open: Open }) {
  const { t } = useApp();
  return (
    <Group title={t("web_tab_features")} lines={64}>
      {byCategory(features).map(([c, some]) => (
        <NavRow key={c} title={categoryTitle(c, t)} icon={<Badge icon={ICONS[c] ?? "other"} />} status={some.length} onClick={() => open(`category:${c}`)} />
      ))}
    </Group>
  );
}

/** Leaves by itself towards the text to take away, or the field for the text to bring back. */
function Backup({ onClose }: { onClose(): void }) {
  const { store, t } = useApp();
  const [step, setStep] = useState<"ask" | "import" | { text: string }>("ask");
  const [draft, setDraft] = useState("");
  if (typeof step === "object") return <TextDialog title={t("web_config_export")} text={step.text} onClose={onClose} />;
  if (step === "import") {
    return (
      <Dialog
        key="import" title={t("web_config_import")} onClose={onClose}
        actions={[{ text: t("web_cancel") }, { text: t("web_config_import"), tone: "accent", disabled: !draft.trim(), run: () => store.importConfig(draft) }]}
      >
        <p className="nk-hint">{t("web_import_hint")}</p>
        <TextArea label={t("web_config_import")} value={draft} onChange={setDraft} rows={8} />
      </Dialog>
    );
  }
  const exportIt = async () => {
    const text = await store.exportConfig();
    if (text !== null) setStep({ text });
    return false;
  };
  return (
    <Dialog
      title={t("web_config")} onClose={onClose}
      actions={[{ text: t("web_config_import"), run: () => { setStep("import"); return false; } }, { text: t("web_config_export"), tone: "accent", run: exportIt }]}
    >
      <p className="nk-say">{t("web_config_desc")}</p>
    </Dialog>
  );
}
