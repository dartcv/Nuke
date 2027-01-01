import { useState } from "react";
import type { FeatureOption } from "../bridge/protocol";
import { useApp } from "../context";
import { Dialog, TextField } from "../nukeui";
import { type EditorProps, useTexts } from "./Options";

const two = (n: number) => String(n).padStart(2, "0");
const parts = (minutes: number) => [Math.floor(minutes / 60), minutes % 60] as const;

export const timeText = (minutes: number) => parts(minutes).map(two).join(":");

const isBelow = (text: string, limit: number) => /^\d{1,2}$/.test(text) && Number(text) < limit;

/** Minutes since midnight, or null when the two are no time of day. */
export const minutesOf = (hour: string, minute: string) => (isBelow(hour, 24) && isBelow(minute, 60) ? Number(hour) * 60 + Number(minute) : null);

export function TimeEditor({ featureId, option, onChange, onClose }: EditorProps<Extract<FeatureOption, { kind: "time" }>>) {
  const { t } = useApp();
  const { title, subtitle } = useTexts(featureId, option);
  const [[hour, minute], setText] = useState(() => parts(option.value).map(two) as [string, string]);
  const value = minutesOf(hour, minute);
  return (
    <Dialog
      title={title} onClose={onClose}
      actions={[{ text: t("web_cancel") }, { text: t("web_confirm"), tone: "accent", disabled: value === null || value === option.value, run: () => value !== null && onChange(value) }]}
    >
      {subtitle && <p className="nk-hint">{subtitle}</p>}
      <div className="time">
        <TextField label={t("web_time_hour")} value={hour} wrong={!isBelow(hour, 24)} inputMode="numeric" maxLength={2} onChange={(text) => setText([text, minute])} />:
        <TextField label={t("web_time_minute")} value={minute} wrong={!isBelow(minute, 60)} inputMode="numeric" maxLength={2} onChange={(text) => setText([hour, text])} />
      </div>
      <p className={`nk-hint ${value === null ? "wrong" : ""}`}>{t("web_time_hint")}</p>
    </Dialog>
  );
}
