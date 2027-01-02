import { type PointerEvent, type ReactNode, useCallback, useEffect, useRef, useState } from "react";
import type { TrayFile, TrayKind, TrayPack, TrayState } from "../bridge/protocol";
import { useApp } from "../context";
import { Button, Dialog, Group, Icon, type IconName, Row, SwitchRow, TextField, useLayer, useLeave } from "../nukeui";
import { inBatches } from "./pictures";

/** How long one tap waits for the second. */
const AGAIN_MS = 1500;
const HOLD_MS = 420;
const NAME = 30;

/** As WeChat writes the length of a voice. */
export function duration(ms: number): string {
  const seconds = Math.max(1, Math.round(ms / 1000));
  return seconds < 60 ? `${seconds}\u2033` : `${Math.floor(seconds / 60)}\u2032${String(seconds % 60).padStart(2, "0")}\u2033`;
}

/** The part of the line that stands for the longest voice WeChat sends; the shortest can still be seen. */
export const share = (ms: number) => Math.min(1, Math.max(0.06, ms / 60_000));

/** What letting go of the sheet does, which has been taken `moved` px down in `ms`. */
export function landing(moved: number, ms: number, isTall: boolean): "close" | "tall" | "low" {
  const isFast = Math.abs(moved) > 24 && Math.abs(moved) / Math.max(ms, 1) > 0.5;
  if (moved < -60 || (moved < 0 && isFast)) return "tall";
  if (moved > (isTall ? 60 : 140) || (moved > 0 && isFast)) return isTall ? "low" : "close";
  return isTall ? "tall" : "low";
}

/** Whether `name` can be given to a pack, whose name was `before`. */
export const isFree = (name: string, packs: TrayPack[], before = "") => name.trim() === before || !packs.some((p) => p.id === name.trim());

type Asked = "settings" | "new" | "rename_pack" | "remove_pack" | "move" | "rename" | "remove";

/** The user's stickers or voices in packs, over the lower part of a chat. */
export function Tray({ kind, title }: { kind: TrayKind; title: string }) {
  const { store, t } = useApp();
  const [leaving, leave] = useLeave(store.close, 220);
  const [state, setState] = useState<TrayState | null>(null);
  const [pack, setPack] = useState("");
  const [chosen, setChosen] = useState<string[] | null>(null);
  const [asked, setAsked] = useState<Asked | null>(null);
  const [armed, arm] = useShortly(AGAIN_MS);
  const [sent, setSent] = useShortly(900);
  const [playing, setPlaying] = useState<{ id: string; ms: number } | null>(null);
  const sheet = useSheet(leave);
  const isVoice = kind === "VOICES";
  const looks = useLooks(isVoice ? "lengths" : "pictures");
  const hold = useHold((id) => setChosen((now) => (now ? now : [id])));
  useLayer(leave);
  useLayer(() => setChosen(null), chosen !== null);

  const show = useCallback((next: TrayState | undefined) => {
    if (!next) return false;
    setState(next);
    setPack(next.shown);
    return true;
  }, []);
  useEffect(() => {
    const read = () => void store.tray("read", {}).then(show);
    read();
    return store.onTray(read);
  }, [store, show]);
  useEffect(() => {
    // Dialogs of this page dim what is under them, which WeChat's window does not do here.
    document.documentElement.toggleAttribute("data-tray", true);
    return () => void document.documentElement.toggleAttribute("data-tray", false);
  }, []);
  useEffect(() => {
    if (!playing) return;
    const timer = setTimeout(() => setPlaying(null), playing.ms);
    return () => clearTimeout(timer);
  }, [playing]);

  const packs = state?.packs ?? [];
  const files = packs.find((p) => p.id === pack)?.files ?? [];
  const on = (key: string) => state?.switches[key] === true;
  const nameOf = (id: string) => id || t("web_tray_first");

  const open = (id: string) => {
    setPack(id);
    setChosen(null);
    sheet.list.current?.scrollTo(0, 0);
    void store.tray("show", { pack: id });
  };
  const stop = () => {
    setPlaying(null);
    void store.tray("stop", {});
  };
  const play = async (id: string) => {
    if (playing?.id === id) return stop();
    const ms = await store.tray("play", { file: id });
    setPlaying(ms === undefined ? null : { id, ms });
  };
  const send = async (id: string) => {
    arm(null);
    if (playing) stop();
    if ((await store.tray("send", { file: id })) === undefined) return;
    if (on("close_after")) leave();
    else setSent(id);
  };
  const tap = (id: string) => {
    if (chosen) return setChosen(chosen.includes(id) ? chosen.filter((c) => c !== id) : [...chosen, id]);
    if (!on("double_tap") || armed === id) return void send(id);
    arm(id);
    if (isVoice && playing?.id !== id) void play(id);
  };
  const turn = (key: string) => (to: boolean) => {
    setState((now) => now && { ...now, switches: { ...now.switches, [key]: to } });
    void store.tray("switch", { key, on: to });
  };
  const add = () => void store.tray("add", { pack });
  /** For a dialog, which stays when it did not work. */
  const change = async (next: Promise<TrayState | undefined>) => {
    const isDone = show(await next);
    if (isDone) setChosen(null);
    return isDone;
  };
  const close = () => setAsked(null);
  const marks = (id: string) => ({
    "data-file": id, "data-chosen": chosen?.includes(id) || undefined, "data-armed": armed === id || undefined, "data-sent": sent === id || undefined,
  });

  return (
    <div className="aside" onClick={(e) => e.target === e.currentTarget && leave()}>
      <div className="tray" role="dialog" aria-modal="true" aria-label={title} tabIndex={-1} ref={sheet.ref} data-leaving={leaving || undefined} data-tall={sheet.isTall || undefined}>
        <header {...sheet.drag}>
          {chosen ? (
            <>
              <Tool icon="close" label={t("web_cancel")} onClick={() => setChosen(null)} />
              <h1>{t("web_tray_selected", chosen.length)}</h1>
              <Tool icon="checks" label={t("web_tray_all")} onClick={() => setChosen(chosen.length === files.length ? [] : files.map((f) => f.id))} />
            </>
          ) : (
            <>
              <h1>{title}</h1>
              <Tool icon="plus" label={t("web_tray_add")} onClick={add} />
              <Tool icon="sliders" label={t("web_tray_settings")} onClick={() => setAsked("settings")} />
            </>
          )}
        </header>
        <nav className="packs" role="tablist" aria-label={title}>
          {packs.map((p) => (
            <button key={p.id} type="button" role="tab" data-press aria-selected={p.id === pack} onClick={() => open(p.id)}>
              {!isVoice && p.files[0] && <Look id={p.files[0].id} want={looks.want} className="cover">{picture(looks.of(p.files[0].id))}</Look>}
              {nameOf(p.id)}<small>{p.files.length}</small>
            </button>
          ))}
          <button type="button" className="more" data-press aria-label={t(isVoice ? "web_tray_new_voices" : "web_tray_new_stickers")} onClick={() => setAsked("new")}><Icon name="plus" size={16} /></button>
        </nav>
        <div className="files" ref={sheet.list} {...hold}>
          {state && files.length === 0 && (
            <div className="nothing">
              <Icon name={isVoice ? "microphone" : "sticker"} size={40} />
              <b>{t(isVoice ? "web_tray_empty_voices" : "web_tray_empty_stickers")}</b>
              <p>{t(isVoice ? "web_tray_empty_voices_text" : "web_tray_empty_stickers_text")}</p>
              <Button tone="accent" onClick={add}>{t("web_tray_add")}</Button>
            </div>
          )}
          {isVoice ? files.map((f) => (
            <Voice
              key={f.id} file={f} ms={looks.of(f.id) as number | undefined} want={looks.want} marks={marks(f.id)} playing={playing?.id === f.id ? playing.ms : null}
              isChoosing={chosen !== null} onPlay={() => void play(f.id)} onTap={() => tap(f.id)}
            />
          )) : (
            <div className="tiles" data-large={on("large") || undefined}>
              {files.map((f) => (
                <Look key={f.id} id={f.id} want={looks.want} className="tile">
                  <button type="button" data-press aria-label={f.name} aria-pressed={chosen?.includes(f.id)} {...marks(f.id)} onClick={() => tap(f.id)}>
                    {picture(looks.of(f.id))}<Sign chosen={chosen?.includes(f.id)} sent={sent === f.id} />
                    {armed === f.id && <span className="again">{t("web_tray_again")}</span>}
                  </button>
                </Look>
              ))}
            </div>
          )}
        </div>
        {chosen && (
          <footer>
            <Act icon="folder" text={t("web_tray_move")} disabled={chosen.length === 0} onClick={() => setAsked("move")} />
            {isVoice && <Act icon="pencil" text={t("web_tray_rename")} disabled={chosen.length !== 1} onClick={() => setAsked("rename")} />}
            <Act icon="trash" text={t("web_tray_delete")} disabled={chosen.length === 0} onClick={() => setAsked("remove")} />
          </footer>
        )}
      </div>

      {asked === "settings" && (
        <Dialog title={t("web_tray_settings")} onClose={close} actions={[{ text: t("web_close") }]}>
          {(shut) => (
            <>
              <Group>
                {Object.keys(state?.switches ?? {}).map((key) => {
                  const option = `option_media_${isVoice ? "voice" : "sticker"}_panel_${key}` as "option_media_sticker_panel_large";
                  return <SwitchRow key={key} title={t(`${option}_title`)} subtitle={t(`${option}_desc`)} on={on(key)} onChange={turn(key)} />;
                })}
              </Group>
              {pack && (
                <Group title={pack}>
                  <Row icon={<Icon name="pencil" size={20} />} title={t("web_tray_rename")} onClick={() => { shut(); setTimeout(setAsked, 170, "rename_pack"); }} />
                  <Row icon={<Icon name="trash" size={20} />} title={t("web_tray_delete")} onClick={() => { shut(); setTimeout(setAsked, 170, "remove_pack"); }} />
                </Group>
              )}
            </>
          )}
        </Dialog>
      )}
      {asked === "new" && (
        <Naming title={t(isVoice ? "web_tray_new_voices" : "web_tray_new_stickers")} packs={packs} onClose={close} onName={(name) => change(store.tray("add_pack", { name }))} />
      )}
      {asked === "rename_pack" && <Naming title={t("web_tray_rename")} packs={packs} before={pack} onClose={close} onName={(name) => change(store.tray("rename_pack", { pack, name }))} />}
      {asked === "rename" && chosen?.[0] && (
        <Naming
          title={t("web_tray_rename")} before={files.find((f) => f.id === chosen[0])?.name ?? ""} onClose={close}
          onName={(name) => change(store.tray("rename", { file: chosen[0]!, name }))}
        />
      )}
      {asked === "remove_pack" && (
        <Dialog title={`${t("web_tray_delete")} ${pack}`} onClose={close} actions={[{ text: t("web_cancel") }, { text: t("web_tray_delete"), tone: "danger", run: () => change(store.tray("remove_pack", { pack })) }]}>
          {files.length > 0 && <p className="nk-say">{t("web_tray_delete_pack", files.length)}</p>}
        </Dialog>
      )}
      {asked === "remove" && chosen && (
        <Dialog
          title={t("web_tray_delete_files", chosen.length)} onClose={close}
          actions={[{ text: t("web_cancel") }, { text: t("web_tray_delete"), tone: "danger", run: () => change(store.tray("remove", { files: chosen })) }]}
        />
      )}
      {asked === "move" && chosen && (
        <Dialog title={t("web_tray_move")} onClose={close} actions={[{ text: t("web_cancel") }]}>
          {(shut) => (
            <Group>
              {packs.filter((p) => p.id !== pack).map((p) => (
                <Row key={p.id} title={nameOf(p.id)} tail={<span className="nk-tail">{p.files.length}</span>} onClick={() => void change(store.tray("move", { files: chosen, pack: p.id })).then((done) => done && shut())} />
              ))}
              <Row title={t(isVoice ? "web_tray_new_voices" : "web_tray_new_stickers")} icon={<Icon name="plus" size={20} />} onClick={() => { shut(); setChosen(null); setTimeout(setAsked, 170, "new"); }} />
            </Group>
          )}
        </Dialog>
      )}
    </div>
  );
}

const Tool = ({ icon, label, onClick }: { icon: IconName; label: string; onClick(): void }) => (
  <button type="button" className="tool" data-press aria-label={label} onClick={onClick}><Icon name={icon} size={22} /></button>
);

const Act = ({ icon, text, disabled, onClick }: { icon: IconName; text: string; disabled: boolean; onClick(): void }) => (
  <button type="button" data-press disabled={disabled} onClick={onClick}><Icon name={icon} size={22} />{text}</button>
);

const picture = (src: string | number | undefined) => (typeof src === "string" ? <img src={src} alt="" draggable={false} /> : null);

/** What a file says of itself at its corner. */
const Sign = ({ chosen, sent }: { chosen?: boolean; sent: boolean }) => (chosen || sent ? <i className="sign"><Icon name="check" size={14} /></i> : null);

/** A line whose length is that of the voice, as the bubble of a voice has it in WeChat; while it plays, the line fills. */
function Voice({ file, ms, want, marks, playing, isChoosing, onPlay, onTap }: {
  file: TrayFile; ms?: number; want(id: string): void; marks: Record<string, string | boolean | undefined>; playing: number | null; isChoosing: boolean; onPlay(): void; onTap(): void;
}) {
  const { t } = useApp();
  return (
    <Look id={file.id} want={want} className="voice">
      <button type="button" className="listen" data-press disabled={isChoosing} aria-label={t(playing ? "web_tray_stop" : "web_tray_play")} onClick={onPlay}><Icon name={playing ? "pause" : "play"} size={18} /></button>
      <button type="button" className="sound" data-press aria-pressed={isChoosing ? marks["data-chosen"] === true : undefined} {...marks} onClick={onTap}>
        <b>{file.name}</b>
        {marks["data-armed"] ? <small>{t("web_tray_again")}</small> : marks["data-sent"] ? <small>{t("web_tray_sent")}</small> : (
          <span>
            {ms !== undefined && <i style={{ width: `${share(ms) * 100}%` }}>{playing && <i style={{ animationDuration: `${playing}ms` }} />}</i>}
            {ms !== undefined && <small>{duration(ms)}</small>}
          </span>
        )}
        <Sign chosen={marks["data-chosen"] === true} sent={marks["data-sent"] === true} />
      </button>
    </Look>
  );
}

/** Asks for a name. A pack cannot have that of another. */
function Naming({ title, before = "", packs = [], onClose, onName }: { title: string; before?: string; packs?: TrayPack[]; onClose(): void; onName(name: string): Promise<boolean> }) {
  const { t } = useApp();
  const [name, setName] = useState(before);
  const isTaken = !isFree(name, packs, before);
  return (
    <Dialog title={title} onClose={onClose} keep actions={[{ text: t("web_cancel") }, { text: t("web_save"), tone: "accent", disabled: !name.trim() || isTaken, run: () => onName(name.trim()) }]}>
      <TextField label={t("web_tray_name")} placeholder={t("web_tray_name")} value={name} maxLength={NAME} wrong={isTaken} onChange={setName} />
      {isTaken && <p className="nk-hint wrong">{t("web_tray_name_taken")}</p>}
    </Dialog>
  );
}

/** Asks for what belongs to a file once it can be seen. */
function Look({ id, want, className, children }: { id: string; want(id: string): void; className: string; children: ReactNode }) {
  const place = useRef<HTMLDivElement>(null);
  useEffect(() => {
    const observer = new IntersectionObserver((seen) => seen.some((s) => s.isIntersecting) && want(id));
    observer.observe(place.current!);
    return () => observer.disconnect();
  }, [id, want]);
  return <div ref={place} className={className}>{children}</div>;
}

/** The pictures or lengths of the files that were seen. */
function useLooks(action: "pictures" | "lengths") {
  const { store } = useApp();
  const [known, setKnown] = useState<Record<string, string | number>>({});
  const [batches] = useState(() => inBatches(8, async (files) => {
    const found = await store.tray(action, { files });
    if (found) setKnown((all) => ({ ...all, ...found }));
  }));
  useEffect(() => batches.stop, [batches]);
  return { want: batches.want, of: (id: string): string | number | undefined => known[id] };
}

/** A value that goes by itself. */
function useShortly(ms: number): [string | null, (value: string | null) => void] {
  const [value, setValue] = useState<string | null>(null);
  useEffect(() => {
    if (value === null) return;
    const timer = setTimeout(() => setValue(null), ms);
    return () => clearTimeout(timer);
  }, [value, ms]);
  return [value, setValue];
}

/** A finger that stays on a file; letting go is no tap then. */
function useHold(onHold: (id: string) => void) {
  const hold = useRef({ timer: 0, x: 0, y: 0, isHeld: false });
  const stop = () => clearTimeout(hold.current.timer);
  useEffect(() => stop, []);
  return {
    onPointerDown: (e: PointerEvent) => {
      const id = (e.target as Element).closest<HTMLElement>("[data-file]")?.dataset.file;
      stop();
      hold.current = { timer: 0, x: e.clientX, y: e.clientY, isHeld: false };
      if (id !== undefined) hold.current.timer = window.setTimeout(() => { hold.current.isHeld = true; onHold(id); }, HOLD_MS);
    },
    onPointerMove: (e: PointerEvent) => { if (Math.hypot(e.clientX - hold.current.x, e.clientY - hold.current.y) > 10) stop(); },
    onPointerUp: stop,
    onPointerCancel: stop,
    onContextMenu: (e: { preventDefault(): void }) => e.preventDefault(),
    onClickCapture: (e: { stopPropagation(): void }) => { if (hold.current.isHeld) e.stopPropagation(); },
  };
}

/** The sheet follows a finger on its head: up makes it tall, down low, and from there closes it. */
function useSheet(leave: () => void) {
  const ref = useRef<HTMLDivElement>(null);
  const list = useRef<HTMLDivElement>(null);
  const from = useRef<{ y: number; time: number; isMoving: boolean } | null>(null);
  const [isTall, setTall] = useState(false);
  useEffect(() => ref.current?.focus(), []);
  const move = (y: number) => { ref.current!.style.transform = y > 0 ? `translateY(${y}px)` : ""; };
  const end = (e: PointerEvent) => {
    const start = from.current;
    from.current = null;
    if (!start?.isMoving) return;
    delete ref.current!.dataset.moving;
    move(0);
    const to = landing(e.clientY - start.y, e.timeStamp - start.time, isTall);
    if (to === "close") leave();
    else setTall(to === "tall");
  };
  const drag = {
    onPointerDown: (e: PointerEvent) => { from.current = { y: e.clientY, time: e.timeStamp, isMoving: false }; },
    onPointerMove: (e: PointerEvent) => {
      const start = from.current;
      if (!start) return;
      const y = e.clientY - start.y;
      if (!start.isMoving && Math.abs(y) > 10) {
        start.isMoving = true;
        ref.current!.dataset.moving = "";
        e.currentTarget.setPointerCapture(e.pointerId);
      }
      if (start.isMoving) move(y);
    },
    onPointerUp: end,
    onPointerCancel: end,
  };
  return { ref, list, drag, isTall };
}
