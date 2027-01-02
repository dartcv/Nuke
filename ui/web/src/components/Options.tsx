import { useState } from "react";
import type { Feature, FeatureOption, Json } from "../bridge/protocol";
import { useApp } from "../context";
import { featureState } from "./Features";
import { argbText, ColorEditor, parseArgb } from "./ColorEditor";
import { GroupsEditor } from "./GroupsEditor";
import { HistoryDialog } from "./History";
import { PeerEditor, PeerNumbersEditor } from "./PeerEditor";
import { PictureTasks } from "./PictureTasks";
import { TimeEditor, timeText } from "./TimeEditor";
import { Button, CheckRow, Chevron, Dialog, Group, NavRow, Pill, Row, SelectRow, Swatch, SwitchRow, TextArea, TextField } from "../nukeui";
import type { FileOption } from "../state";

const same = (a: Json, b: Json) => JSON.stringify(a) === JSON.stringify(b);
const linesOf = (text: string) => text.split("\n").map((l) => l.trim()).filter(Boolean);

/** A feature's options. All changes are a draft until they are saved together. */
export function OptionsDialog({ feature, title, onClose }: { feature: Feature; title: string; onClose(): void }) {
  const { store, t } = useApp();
  const [saved] = useState(feature.options);
  const [draft, setDraft] = useState(saved);
  const [editing, setEditing] = useState<string | null>(null);
  const [history, setHistory] = useState(false);
  const [inTask, setInTask] = useState(false);
  const change = (key: string, value: Json) => setDraft((all) => all.map((o) => (o.key === key ? ({ ...o, value } as FeatureOption) : o)));
  const changed = draft.filter((o, i) => !same(o.value, saved[i]!.value));
  const edited = draft.find((o): o is ValueOption => o.key === editing && o.kind !== "action" && o.kind !== "file" && o.kind !== "peer_pictures");
  return (
    <Dialog
      title={title} onClose={onClose} behind={edited !== undefined || history || inTask}
      actions={[
        { text: t("web_cancel") },
        { text: t("web_save"), tone: "accent", disabled: changed.length === 0, run: () => changed.forEach((o) => store.setOption(feature.id, o.key, o.value)) },
      ]}
    >
      {feature.hasRecords && <Group><NavRow title={t("web_records_title")} subtitle={t("web_records_desc")} onClick={() => setHistory(true)} /></Group>}
      <Group>
        {draft.map((o) => (o.kind === "action" ? <ActionRow key={o.key} featureId={feature.id} option={o} unsaved={changed.length > 0} />
          : o.kind === "file" ? <FileRow key={o.key} featureId={feature.id} option={o} />
          : o.kind === "peer_pictures" ? <PictureTasks key={o.key} featureId={feature.id} option={o} onChange={(value) => change(o.key, value)} onOpen={setInTask} />
          : <OptionRow key={o.key} featureId={feature.id} option={o} onChange={(value) => change(o.key, value)} onOpen={() => setEditing(o.key)} />))}
      </Group>
      {history && <HistoryDialog featureId={feature.id} onClose={() => setHistory(false)} />}
      {edited && <Editor featureId={feature.id} option={edited} onChange={(value) => change(edited.key, value)} onClose={() => setEditing(null)} />}
    </Dialog>
  );
}

export function useTexts(featureId: string, option: FeatureOption) {
  const { t } = useApp();
  const base = `option_${featureId.replace(/\./g, "_")}_${option.key}`;
  return { title: t.find(`${base}_title`) ?? option.key, subtitle: t.find(`${base}_desc`), choice: (v: string) => t.find(`${base}_${v.toLowerCase()}`) ?? v };
}

type ActionOption = Extract<FeatureOption, { kind: "action" }>;
type ValueOption = Exclude<FeatureOption, ActionOption | FileOption | { kind: "peer_pictures" }>;

/** A button. It goes by what is saved, and only a feature that runs can do something. */
function ActionRow({ featureId, option, unsaved }: { featureId: string; option: ActionOption; unsaved: boolean }) {
  const { state, store, t } = useApp();
  const { title, subtitle } = useTexts(featureId, option);
  const [busy, setBusy] = useState(false);
  const feature = state.features?.find((f) => f.id === featureId);
  const problem = !feature?.installed ? (feature && featureState(feature, t)?.text) ?? t("web_action_off") : unsaved && t("web_action_unsaved");
  const run = () => {
    setBusy(true);
    void store.runAction(featureId, option.key).then(() => setBusy(false));
  };
  return (
    <Row
      title={title} subtitle={subtitle} more={problem && <Pill tone="text-2">{problem}</Pill>}
      aside={<Button tone="accent" disabled={busy || problem !== false} onClick={run}>{t("web_action_run")}</Button>}
    />
  );
}

/** A file is no part of the draft: it is stored when it is chosen, and gone when it is removed. */
function FileRow({ featureId, option }: { featureId: string; option: FileOption }) {
  const { state, store, t } = useApp();
  const { title, subtitle } = useTexts(featureId, option);
  const now = state.features?.find((f) => f.id === featureId)?.options.find((o): o is FileOption => o.key === option.key && o.kind === "file") ?? option;
  const name = now.value.slice(now.value.indexOf("/") + 1);
  return (
    <Row
      title={title} subtitle={subtitle} more={<span className="value">{name || t("web_option_empty")}</span>} onClick={() => void store.chooseFile(featureId, option)}
      tail={<span className="nk-tail"><Chevron /></span>} aside={name && <Button onClick={() => void store.removeFile(featureId, option.key)}>{t("web_clear")}</Button>}
    />
  );
}

function OptionRow({ featureId, option, onChange, onOpen }: { featureId: string; option: ValueOption; onChange(value: Json): void; onOpen(): void }) {
  const { t } = useApp();
  const { title, subtitle, choice } = useTexts(featureId, option);
  switch (option.kind) {
    case "bool": return <SwitchRow title={title} subtitle={subtitle} on={option.value} onChange={onChange} />;
    case "enum": return <SelectRow title={title} subtitle={subtitle} value={option.value} onChange={onChange} options={option.values.map((v) => ({ value: v, text: choice(v) }))} />;
    case "int": return <NavRow title={title} subtitle={subtitle} status={option.value} onClick={onOpen} />;
    case "secret":
    case "string": return <NavRow title={title} subtitle={subtitle} status={option.value || t("web_option_empty")} onClick={onOpen} />;
    case "enum_set": return <NavRow title={title} subtitle={subtitle} status={t("web_option_chosen", option.value.length)} onClick={onOpen} />;
    case "peer_list": return <NavRow title={title} subtitle={subtitle} status={t("web_option_chosen", option.value.length)} onClick={onOpen} />;
    case "peer_numbers": return <NavRow title={title} subtitle={subtitle} status={t("web_peers_numbers", option.value.length)} onClick={onOpen} />;
    case "peer_groups": return <NavRow title={title} subtitle={subtitle} status={t("web_option_entries", option.value.length)} onClick={onOpen} />;
    case "time": return <NavRow title={title} subtitle={subtitle} status={timeText(option.value)} onClick={onOpen} />;
    case "color": {
      const color = parseArgb(option.value);
      return <NavRow title={title} subtitle={subtitle} status={color ? <span className="colour">{argbText(color)}<Swatch color={color.hex} opacity={color.opacity} /></span> : t("web_option_empty")} onClick={onOpen} />;
    }
    case "string_list": return <NavRow title={title} subtitle={subtitle} status={t("web_option_entries", option.value.length)} onClick={onOpen} />;
  }
}

export interface EditorProps<O> { featureId: string; option: O; onChange(value: Json): void; onClose(): void }

/** Every option without a switch or a menu has a dialog of its own, which stands in for the first one. */
const Editor = ({ option, ...rest }: EditorProps<ValueOption>) =>
  option.kind === "enum_set" ? <ChoiceEditor option={option} {...rest} /> : option.kind === "peer_list" ? <PeerEditor option={option} {...rest} />
    : option.kind === "peer_numbers" ? <PeerNumbersEditor option={option} {...rest} /> : option.kind === "peer_groups" ? <GroupsEditor option={option} {...rest} />
    : option.kind === "color" ? <ColorEditor option={option} {...rest} /> : option.kind === "time" ? <TimeEditor option={option} {...rest} /> : <TextEditor option={option} {...rest} />;

function ChoiceEditor({ featureId, option, onChange, onClose }: EditorProps<Extract<FeatureOption, { kind: "enum_set" }>>) {
  const { t } = useApp();
  const { title, subtitle, choice } = useTexts(featureId, option);
  const [chosen, setChosen] = useState(option.value);
  // In the order of the choices, so that ticking back and forth is no change.
  const toggle = (v: string, on: boolean) => setChosen((all) => option.values.filter((x) => (x === v ? on : all.includes(x))));
  return (
    <Dialog
      title={title} onClose={onClose}
      actions={[{ text: t("web_cancel") }, { text: t("web_confirm"), tone: "accent", disabled: same(chosen, option.value), run: () => onChange(chosen) }]}
    >
      {subtitle && <p className="nk-hint">{subtitle}</p>}
      <Group>{option.values.map((v) => <CheckRow key={v} title={choice(v)} on={chosen.includes(v)} onChange={(on) => toggle(v, on)} />)}</Group>
    </Dialog>
  );
}

function TextEditor({ featureId, option, onChange, onClose }: EditorProps<Exclude<ValueOption, { kind: "enum_set" | "peer_list" | "peer_numbers" | "peer_groups" | "color" | "time" }>>) {
  const { t } = useApp();
  const { title, subtitle } = useTexts(featureId, option);
  const [text, setText] = useState(Array.isArray(option.value) ? option.value.join("\n") : String(option.value));
  let value: Json = text;
  let hint: string | null = null;
  let wrong = false;
  if (option.kind === "int") {
    value = Number(text);
    wrong = !/^-?\d+$/.test(text) || value < option.min || value > option.max;
    hint = t("web_option_range", option.min, option.max);
  } else if (option.kind === "string_list") {
    value = linesOf(text);
    wrong = value.length > option.maxItems;
    hint = t("web_option_lines", option.maxItems);
  }
  return (
    <Dialog
      title={title} onClose={onClose}
      actions={[{ text: t("web_cancel") }, { text: t("web_confirm"), tone: "accent", disabled: wrong || same(value, option.value), run: () => onChange(value) }]}
    >
      {subtitle && <p className="nk-hint">{subtitle}</p>}
      {option.kind === "string_list" ? <TextArea label={title} value={text} onChange={setText} rows={6} wrong={wrong} /> : (
        <TextField
          label={title} value={text} onChange={setText} wrong={wrong} inputMode={option.kind === "int" ? "numeric" : "text"}
          maxLength={"maxLength" in option ? option.maxLength : undefined}
        />
      )}
      {hint && <p className={`nk-hint ${wrong ? "wrong" : ""}`}>{hint}</p>}
    </Dialog>
  );
}
