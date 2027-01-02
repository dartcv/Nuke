import { useEffect, useRef, useState } from "react";
import { type FeatureOption, kindOf, type PeerEntry, type PeerKind } from "../bridge/protocol";
import { useApp } from "../context";
import type { StringKey } from "../i18n/keys.gen";
import { Avatar, CheckRow, Dialog, Group, Row, SelectRow, TextField } from "../nukeui";
import { describe } from "../state";
import { type EditorProps, useTexts } from "./Options";
import { inBatches } from "./pictures";

type PeerOption = Extract<FeatureOption, { kind: "peer_list" }>;
type PeerNumbersOption = Extract<FeatureOption, { kind: "peer_numbers" }>;
export type PeerRow = PeerEntry & { known: boolean };

const KINDS: Record<PeerKind, StringKey> = { friend: "web_peers_friends", group: "web_peers_group", official: "web_peers_official" };

/** What there is to choose from, in the order of the menu. */
export const kindsOf = ({ groups, official }: { groups: boolean; official?: boolean }): PeerKind[] =>
  ["friend", ...(groups ? ["group" as const] : []), ...(official ? ["official" as const] : [])];

/** The list to open with: the first with something chosen in it. */
export const firstKind = (kinds: PeerKind[], chosen: string[]): PeerKind => kinds.find((kind) => chosen.some((id) => kindOf(id) === kind)) ?? kinds[0]!;

/** What a list shows: the chosen ones first, those that WeChat does not list any more among them. */
export function peerRows(peers: PeerEntry[], first: string[], kind: PeerKind, search: string): PeerRow[] {
  const byId = new Map(peers.map((p) => [p.id, p]));
  const needle = search.trim().toLowerCase();
  const chosen = first.map((id) => {
    const peer = byId.get(id);
    return peer ? { ...peer, known: true } : { id, name: id, kind: kindOf(id), known: false };
  });
  const before = new Set(first);
  const others = peers.filter((p) => !before.has(p.id)).map((p) => ({ ...p, known: true }));
  return [...chosen, ...others].filter((p) => p.kind === kind && p.name.toLowerCase().includes(needle));
}

const SHOWN = 200;

/** Asks for the pictures of the rows that come into view: some people have thousands of contacts. */
export function usePictures() {
  const { store } = useApp();
  const [pictures, setPictures] = useState<Record<string, string>>({});
  const [batches] = useState(() => inBatches(16, async (ids) => {
    const found = await store.loadPictures(ids);
    setPictures((all) => ({ ...all, ...found }));
  }));
  useEffect(() => batches.stop, [batches]);
  return (p: PeerRow) => <Picture peer={p} src={pictures[p.id]} onSeen={batches.want} />;
}

function Picture({ peer, src, onSeen }: { peer: PeerRow; src?: string; onSeen(id: string): void }) {
  const place = useRef<HTMLSpanElement>(null);
  const { id, known } = peer;
  useEffect(() => {
    if (!known) return;
    const observer = new IntersectionObserver((seen) => seen.some((s) => s.isIntersecting) && onSeen(id));
    observer.observe(place.current!);
    return () => observer.disconnect();
  }, [id, known, onSeen]);
  return <Avatar ref={place} name={peer.name} src={src} />;
}

/** What the pickers share: the menu of lists and the search, the rows, and what may go wrong with them. `chosen` counts when it opens. */
function usePeers(kinds: PeerKind[], chosen: string[]) {
  const { store, t } = useApp();
  const [peers, setPeers] = useState<PeerEntry[] | null>(null);
  const [error, setError] = useState<string | null>(null);
  const [search, setSearch] = useState("");
  // These stand where they were, so that no row moves under the finger.
  const [first] = useState(chosen);
  const [kind, setKind] = useState(() => firstKind(kinds, chosen));
  const picture = usePictures();
  const load = () => {
    setError(null);
    store.loadPeers().then(setPeers, (e: unknown) => setError(describe(e)));
  };
  useEffect(load, [store]);
  const rows = peerRows(peers ?? [], first, kind, search);
  const notice = error !== null ? <Row title={t("web_load_failed")} subtitle={`${t("web_peers_failed")} ${error}`} onClick={load} />
    : peers === null ? <Row title={t("web_peers_loading")} /> : rows.length === 0 && <Row title={t("web_peers_none")} />;
  const label = t("web_peers_search");
  const tools = (
    <>
      {kinds.length > 1 && (
        <Group>
          <SelectRow<PeerKind> title={t("web_peers_list")} value={kind} options={kinds.map((k) => ({ value: k, text: t(KINDS[k]) }))} onChange={setKind} />
        </Group>
      )}
      <TextField label={label} placeholder={label} icon="search" value={search} onChange={setSearch} clear={t("web_clear")} />
    </>
  );
  const texts = (p: PeerRow) => ({ title: p.name, subtitle: !p.known && t("web_peers_unknown"), icon: picture(p) });
  return { tools, notice, texts, rows: rows.slice(0, SHOWN), more: rows.length > SHOWN && t("web_peers_more", rows.length - SHOWN) };
}

/** Ticks conversations; what is chosen comes in the order of ticking. Where only one can be, it takes the place of the one before. */
export function PeerPicker({ chosen, kinds, limit, onChange }: { chosen: string[]; kinds: PeerKind[]; limit: number; onChange(chosen: string[]): void }) {
  const { t } = useApp();
  const { tools, notice, texts, rows, more } = usePeers(kinds, chosen);
  const toggle = (id: string, on: boolean) => onChange(!on ? chosen.filter((x) => x !== id) : limit === 1 ? [id] : [...chosen, id]);
  return (
    <>
      {tools}
      <Group>
        {notice}
        {rows.map((p) => <CheckRow key={p.id} {...texts(p)} on={chosen.includes(p.id)} onChange={(on) => toggle(p.id, on)} />)}
      </Group>
      {/* With the number, since some of them may be in another list. */}
      <p className={`nk-hint ${chosen.length > limit ? "wrong" : ""}`}>{t("web_option_chosen", chosen.length)} · {more || t("web_peers_limit", limit)}</p>
    </>
  );
}

/** Lets the user tap one conversation, which closes it. Those in `taken` already have what this is for. */
export function PeerChooser({ title, kinds, chosen, taken, onChoose, onClose }: {
  title: string; kinds: PeerKind[]; chosen: string[]; taken: string[]; onChoose(peer: PeerEntry): void; onClose(): void;
}) {
  const { t } = useApp();
  const { tools, notice, texts, rows, more } = usePeers(kinds, chosen);
  return (
    <Dialog title={title} onClose={onClose} actions={[{ text: t("web_cancel") }]}>
      {(leave) => (
        <>
          {tools}
          <Group>
            {notice}
            {rows.map((p) => {
              const isTaken = taken.includes(p.id);
              return <Row key={p.id} {...texts(p)} {...(isTaken && { subtitle: t("web_tasks_taken") })} disabled={isTaken} onClick={() => { onChoose(p); leave(); }} />;
            })}
          </Group>
          {more && <p className="nk-hint">{more}</p>}
        </>
      )}
    </Dialog>
  );
}

export function PeerEditor({ featureId, option, onChange, onClose }: EditorProps<PeerOption>) {
  const { t } = useApp();
  const { title, subtitle } = useTexts(featureId, option);
  const [chosen, setChosen] = useState(option.value);
  const same = chosen.length === option.value.length && chosen.every((id) => option.value.includes(id));
  const tooMany = chosen.length > option.maxItems;
  return (
    <Dialog
      title={title} onClose={onClose}
      actions={[{ text: t("web_cancel") }, { text: t("web_confirm"), tone: "accent", disabled: same || tooMany, run: () => onChange(chosen) }]}
    >
      {subtitle && <p className="nk-hint">{subtitle}</p>}
      <PeerPicker chosen={chosen} kinds={kindsOf(option)} limit={option.maxItems} onChange={setChosen} />
    </Dialog>
  );
}

const EVERY = "*";

/** Splits "id=number" entries. */
export const numbersOf = (entries: string[]): Record<string, string> =>
  Object.fromEntries(entries.map((e) => [e.slice(0, e.lastIndexOf("=")), e.slice(e.lastIndexOf("=") + 1)]));

/** The entries for what was typed; null when some of it is no number in the range. Empty means none. */
export function entriesOf(numbers: Record<string, string>, min: number, max: number): string[] | null {
  const filled = Object.entries(numbers).map(([id, text]) => [id, text.trim()] as const).filter(([, text]) => text !== "");
  return filled.every(([, text]) => isNumber(text, min, max)) ? filled.map(([id, text]) => `${id}=${Number(text)}`) : null;
}

const isNumber = (text: string, min: number, max: number) => /^\d+$/.test(text) && Number(text) >= min && Number(text) <= max;

/** Takes a number for each conversation, and one for the rest. */
export function PeerNumbersEditor({ featureId, option, onChange, onClose }: EditorProps<PeerNumbersOption>) {
  const { t } = useApp();
  const { title, subtitle } = useTexts(featureId, option);
  const { tools, notice, texts, rows, more } = usePeers(kindsOf(option), Object.keys(numbersOf(option.value)).filter((id) => id !== EVERY));
  const [numbers, setNumbers] = useState(() => numbersOf(option.value));
  const entries = entriesOf(numbers, option.min, option.max);
  const wrong = entries === null || entries.length > option.maxItems;
  const same = entries !== null && [...entries].sort().join() === [...option.value].sort().join();
  const filled = Object.values(numbers).filter((text) => text.trim() !== "").length;
  const field = (id: string, name: string, keep: string) => (
    <div className="nk-number">
      <TextField
        label={name} value={numbers[id] ?? ""} placeholder={keep} inputMode="numeric" onChange={(text) => setNumbers((all) => ({ ...all, [id]: text }))}
        wrong={!!numbers[id]?.trim() && !isNumber(numbers[id].trim(), option.min, option.max)}
      />
    </div>
  );
  return (
    <Dialog
      title={title} onClose={onClose}
      actions={[{ text: t("web_cancel") }, { text: t("web_confirm"), tone: "accent", disabled: same || wrong, run: () => onChange(entries!) }]}
    >
      {subtitle && <p className="nk-hint">{subtitle}</p>}
      {tools}
      <Group>
        <Row title={t("web_peers_every")} tail={field(EVERY, t("web_peers_every"), t("web_peers_keep"))} />
        {notice}
        {rows.map((p) => <Row key={p.id} {...texts(p)} tail={field(p.id, p.name, numbers[EVERY]?.trim() || t("web_peers_keep"))} />)}
      </Group>
      <p className={`nk-hint ${wrong ? "wrong" : ""}`}>
        {t("web_peers_numbers", filled)} · {more || t("web_peers_number_range", option.min, option.max)}
      </p>
    </Dialog>
  );
}
