import type { ReactNode } from "react";
import type { Language } from "../bridge/protocol";
import { useApp } from "../context";
import { SelectRow } from "../nukeui";

/** The choice of the module's language, which takes effect at once. */
export function LanguageRow({ icon }: { icon: ReactNode }) {
  const { state, store, t } = useApp();
  const languages: { value: Language; text: string }[] = [
    { value: "system", text: t("web_language_system") },
    { value: "zh-Hans", text: t("web_language_hans") },
    { value: "zh-Hant", text: t("web_language_hant") },
    { value: "en", text: t("web_language_en") },
  ];
  return <SelectRow title={t("web_language")} icon={icon} value={state.settings?.language ?? "system"} options={languages} onChange={(v) => void store.setLanguage(v)} />;
}
