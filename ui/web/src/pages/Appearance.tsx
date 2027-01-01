import { useState } from "react";
import type { Settings } from "../bridge/protocol";
import { LanguageRow } from "../components/LanguageRow";
import { colorTexts } from "../components/ColorEditor";
import { useApp } from "../context";
import { Badge, ColorDialog, DEFAULT_ACCENT, Empty, Group, NavRow, Page, Row, SelectRow, SliderRow, Swatch, SwitchRow, withRecent } from "../nukeui";

/** How the page looks and feels. */
export function Appearance({ back }: { back(): void }) {
  const { state, store, t } = useApp();
  const [choosing, setChoosing] = useState(false);
  const s = state.settings;
  const title = t("web_appearance");
  if (!s) return <Page title={title} back={back} backLabel={t("web_back")}><Empty title={t("web_load_failed")} /></Page>;
  const themes: { value: Settings["theme"]; text: string }[] = [
    { value: "system", text: t("web_language_system") }, { value: "light", text: t("web_theme_light") }, { value: "dark", text: t("web_theme_dark") },
  ];
  const accent = s.accent ?? DEFAULT_ACCENT;
  const slide = (name: "backgroundBlur" | "backgroundDim" | "cardOpacity") => ({
    value: s[name], onChange: (value: number) => store.preview({ [name]: value }), onDone: (value: number) => void store.setSettings({ [name]: value }),
  });
  return (
    <Page title={title} back={back} backLabel={t("web_back")}>
      <Group lines={64}>
        <SelectRow title={t("web_theme")} icon={<Badge icon="theme" />} value={s.theme} options={themes} onChange={(theme) => void store.setSettings({ theme })} />
        <LanguageRow icon={<Badge icon="language" />} />
        <NavRow title={t("web_accent")} icon={<Swatch color={accent} />} status={accent} onClick={() => setChoosing(true)} />
        <SwitchRow
          title={t("web_haptics")} subtitle={t("web_haptics_desc")} icon={<Badge icon="vibrate" />} on={s.haptics}
          // The first vibration tells that it works.
          onChange={(haptics) => void store.setSettings({ haptics }).then(() => store.vibrate(true))}
        />
      </Group>
      <Group title={t("web_background")} lines={14}>
        <NavRow
          title={t("web_background_choose")} subtitle={t("web_background_desc")} icon={<Badge icon="picture" />}
          // A larger picture would show no more.
          onClick={() => void store.chooseBackground(Math.round(Math.max(screen.width, screen.height) * devicePixelRatio))}
        />
        {s.hasBackground && [
          <SliderRow key="blur" label={t("web_background_blur")} min={0} max={40} text={`${s.backgroundBlur}`} {...slide("backgroundBlur")} />,
          <SliderRow key="dim" label={t("web_background_dim")} min={0} max={100} text={`${s.backgroundDim}%`} {...slide("backgroundDim")} />,
          <SliderRow key="card" label={t("web_card_opacity")} min={20} max={100} text={`${s.cardOpacity}%`} {...slide("cardOpacity")} />,
          <SwitchRow key="cardblur" title={t("web_card_blur")} subtitle={t("web_card_blur_desc")} on={s.cardBlur} onChange={(cardBlur) => void store.setSettings({ cardBlur })} />,
          <Row key="remove" title={t("web_background_remove")} icon={<Badge icon="trash" tone="danger" />} onClick={() => void store.setBackground(null)} />,
        ]}
      </Group>
      {choosing && (
        <ColorDialog
          value={accent} recent={s.recentAccents} onClose={() => setChoosing(false)}
          texts={colorTexts(t("web_accent"), t)}
          // No choice is stored for the default, so that a later default reaches everybody.
          onSave={(hex) => void store.setSettings({ accent: hex === DEFAULT_ACCENT ? null : hex, recentAccents: withRecent(s.recentAccents, hex) })}
        />
      )}
    </Page>
  );
}
