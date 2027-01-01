import { useState } from "react";
import { useApp } from "../context";
import type { StringKey } from "../i18n/keys.gen";
import { type Component, COMPONENTS, licenseText } from "../licenses";
import { Code, Dialog, Group, NavRow, Page } from "../nukeui";

const PARTS: Record<(typeof COMPONENTS)[number]["part"], StringKey> = { page: "web_licenses_page", module: "web_licenses_module", native: "web_licenses_native" };

/** The third-party code in the module, each with the whole text of its license. */
export function Licenses({ back }: { back(): void }) {
  const { t } = useApp();
  const [shown, show] = useState<Component | null>(null);
  return (
    <Page title={t("web_licenses")} back={back} backLabel={t("web_back")}>
      <p className="nk-hint note">{t("web_licenses_desc")}</p>
      {COMPONENTS.map(({ part, items }) => (
        <Group key={part} title={t(PARTS[part])} lines={14}>
          {items.map((c) => <NavRow key={c.name} title={c.name} subtitle={c.by} status={c.license.split(" ")[0]} onClick={() => show(c)} />)}
        </Group>
      ))}
      {shown && (
        <Dialog title={shown.name} onClose={() => show(null)} actions={[{ text: t("web_close"), tone: "accent" }]}>
          <Code>{shown.license}<br />{shown.url}</Code>
          <p className="license">{shown.by}{"\n\n"}{licenseText(shown)}</p>
        </Dialog>
      )}
    </Page>
  );
}
