import { useEffect, useState } from "react";
import type { Template } from "../bridge/protocol";
import { useApp } from "../context";
import { format } from "../i18n/i18n";
import { Badge, CheckRow, Dialog, Group } from "../nukeui";
import { LanguageRow } from "./LanguageRow";

/** What new users are asked when the page opens for the first time. */
export function Welcome({ onClose }: { onClose(): void }) {
  const { store, t } = useApp();
  const [templates, setTemplates] = useState<Template[]>([]);
  const [chosen, choose] = useState<string | null>(null);
  useEffect(() => void store.loadTemplates().then(setTemplates), [store]);
  return (
    <Dialog
      title={t("web_welcome")} keep onClose={onClose}
      actions={[{ text: t("web_welcome_done"), tone: "accent", run: async () => { if (chosen) await store.applyTemplate(chosen); return true; } }]}
    >
      <p className="nk-say">{t("web_welcome_desc")}</p>
      <Group><LanguageRow icon={<Badge icon="language" />} /></Group>
      {templates.length > 0 && (
        <Group title={t("web_template")}>
          <CheckRow title={t("web_template_none")} subtitle={t("web_template_none_desc")} on={chosen === null} onChange={() => choose(null)} />
          {templates.map(({ id, features }) => (
            <CheckRow
              key={id} title={t.find(`web_template_${id}`) ?? id} subtitle={format(t.find(`web_template_${id}_desc`) ?? "", [features.length])}
              on={chosen === id} onChange={() => choose(id)}
            />
          ))}
        </Group>
      )}
    </Dialog>
  );
}
