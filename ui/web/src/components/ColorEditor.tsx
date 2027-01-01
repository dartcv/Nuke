import type { FeatureOption } from "../bridge/protocol";
import { useApp } from "../context";
import type { Translate } from "../i18n/i18n";
import { ColorDialog, withRecent } from "../nukeui";
import { type EditorProps, useTexts } from "./Options";

interface Color { hex: string; opacity: number }

/** Android's #AARRGGBB in the parts that the user sets; null for none. */
export const parseArgb = (argb: string): Color | null =>
  argb === "" ? null : { hex: `#${argb.slice(3)}`, opacity: Math.round((parseInt(argb.slice(1, 3), 16) / 255) * 100) };

export const toArgb = ({ hex, opacity }: Color) =>
  `#${Math.round((opacity / 100) * 255).toString(16).padStart(2, "0").toUpperCase()}${hex.slice(1)}`;

/** The opacity only where there is something to say about it. */
export const argbText = ({ hex, opacity }: Color) => (opacity === 100 ? hex : `${hex} ${opacity}%`);

export const colorTexts = (title: string, t: Translate) => ({
  title, presets: t("web_accent_presets"), recent: t("web_accent_recent"), custom: t("web_accent_custom"), palette: t("web_accent_palette"),
  hue: t("web_accent_hue"), wrong: t("web_accent_wrong"), cancel: t("web_cancel"), save: t("web_save"), clear: t("web_clear"), opacity: t("web_color_opacity"),
});

/** Colours chosen here are offered next time, as those for the page itself are. */
export function ColorEditor({ featureId, option, onChange, onClose }: EditorProps<Extract<FeatureOption, { kind: "color" }>>) {
  const { state, store, t } = useApp();
  const { title } = useTexts(featureId, option);
  const color = parseArgb(option.value);
  const recent = state.settings?.recentAccents ?? [];
  const save = (hex: string, opacity: number) => {
    onChange(toArgb({ hex, opacity }));
    void store.setSettings({ recentAccents: withRecent(recent, hex) });
  };
  return (
    <ColorDialog
      value={color?.hex ?? null} opacity={color?.opacity ?? 100} recent={recent} texts={{ ...colorTexts(title, t), save: t("web_confirm") }}
      onSave={save} onClear={() => onChange("")} onClose={onClose}
    />
  );
}
