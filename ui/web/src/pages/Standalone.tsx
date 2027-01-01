import { useState } from "react";
import type { AppStatus } from "../bridge/protocol";
import { useLinks } from "../components/Links";
import { useApp } from "../context";
import type { StringKey } from "../i18n/keys.gen";
import { Badge, Code, Dialog, Group, type IconName, NavRow, type Open, Page, Pages, Row, StatusCard, SwitchRow, type Tone, Version } from "../nukeui";
import { Appearance } from "./Appearance";
import { Licenses } from "./Licenses";

const STATES: Record<AppStatus["state"], { title: StringKey; desc: StringKey; icon: IconName; tone: Tone }> = {
  ACTIVE: { title: "web_app_active", desc: "web_app_active_desc", icon: "shield", tone: "success" },
  STALE: { title: "web_app_stale", desc: "web_app_stale_desc", icon: "refresh", tone: "warning" },
  UNSUPPORTED: { title: "web_app_unsupported", desc: "web_app_unsupported_desc", icon: "bug", tone: "danger" },
  OUT_OF_SCOPE: { title: "web_app_out_of_scope", desc: "web_app_out_of_scope_desc", icon: "module", tone: "warning" },
  NONE: { title: "web_app_none", desc: "web_app_none_desc", icon: "info", tone: "text-2" },
};
const GUIDES: Record<"xposed" | "zygisk", { title: StringKey; steps: StringKey[] }> = {
  xposed: { title: "web_guide_xposed", steps: ["web_guide_enable", "web_guide_scope", "web_guide_restart"] },
  zygisk: { title: "web_guide_zygisk", steps: ["web_guide_zygisk_export", "web_guide_zygisk_install", "web_guide_zygisk_enable"] },
};

/** The module's own app: whether the module works and how to enable it. The features are in the host, with their settings. */
export const Standalone = () => (
  <Pages home={(open) => <Main open={open} />}>
    {(page, close) => (page === "licenses" ? <Licenses back={close} /> : <Appearance back={close} />)}
  </Pages>
);

function Main({ open }: { open: Open }) {
  const { state, store, t } = useApp();
  const [shown, show] = useState<"xposed" | "zygisk" | "hide" | null>(null);
  const close = () => show(null);
  const { app } = state;
  const links = useLinks();
  return (
    <Page title={t("app_name")}>
      <Status />
      <Group lines={64}>
        <NavRow title={t("web_open_in_host")} subtitle={t("web_guide_open")} icon={<Badge icon="open" />} onClick={() => void store.openHost()} />
      </Group>
      <Group title={t("web_guide")} lines={64}>
        <NavRow title={t("web_guide_xposed")} icon={<Badge icon="module" />} onClick={() => show("xposed")} />
        <NavRow title={t("web_guide_zygisk")} icon={<Badge icon="power" />} onClick={() => show("zygisk")} />
        <NavRow title={t("web_export")} subtitle={t("web_export_desc")} icon={<Badge icon="package" />} onClick={() => void store.exportApk()} />
      </Group>
      <Group title={t("web_app_this")} lines={64}>
        <NavRow title={t("web_appearance")} icon={<Badge icon="theme" />} onClick={() => open("appearance")} />
        {app && (
          <SwitchRow
            title={t("web_app_icon")} subtitle={t("web_app_icon_desc")} icon={<Badge icon="apps" />} on={app.iconShown}
            onChange={(on) => (on ? void store.showIcon(true) : show("hide"))}
          />
        )}
      </Group>
      <Group title={t("web_about")} lines={64}>
        <Row title={t("web_info_build")} icon={<Badge icon="info" />} more={<Code>{state.info.buildId}</Code>} />
        <NavRow title={t("web_licenses")} icon={<Badge icon="license" />} onClick={() => open("licenses")} />
        {links}
      </Group>
      <Version>{t("web_version_text", state.info.version)}</Version>
      {shown === "hide" && (
        <Dialog
          title={t("web_app_icon_hide")} onClose={close}
          actions={[{ text: t("web_cancel") }, { text: t("web_app_icon_hide"), tone: "accent", run: () => void store.showIcon(false) }]}
        >
          {/* Without a framework nothing else opens it. */}
          <p className="nk-say">{t(app?.framework ? "web_app_icon_hide_desc" : "web_app_icon_hide_none")}</p>
        </Dialog>
      )}
      {shown && shown !== "hide" && (
        <Dialog title={t(GUIDES[shown].title)} onClose={close} actions={[{ text: t("web_close"), tone: "accent" }]}>
          <ol className="steps">{GUIDES[shown].steps.map((step) => <li key={step}>{t(step)}</li>)}</ol>
        </Dialog>
      )}
    </Page>
  );
}

function Status() {
  const { state: { app }, store, t } = useApp();
  if (!app) return <StatusCard title={t("web_load_failed")} subtitle={t("web_retry")} icon="refresh" tone="danger" onClick={() => void store.refreshApp()} />;
  const { title, desc, icon, tone } = STATES[app.state];
  const framework = app.framework && (app.api ? `${app.framework} (API ${app.api})` : app.framework);
  return <StatusCard title={t(title)} subtitle={t(desc, framework ?? "")} icon={icon} tone={tone} onClick={() => void store.refreshApp()} />;
}
