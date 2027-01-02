import { type PointerEvent, useEffect, useMemo, useRef, useState } from "react";
import type { Conversation, DialogContent } from "../bridge/protocol";
import { kindOf } from "../bridge/protocol";
import { useApp } from "../context";
import { Avatar, Group, Icon, type IconName, Row, useLayer, useLeave } from "../nukeui";
import { usePictures } from "./PeerEditor";
import { lunarDate, moonAge, moonPath, type Rgb, skyAt } from "./sky";

/** By the names of Shortcut in Shortcuts.kt. */
export const ICONS: Record<string, IconName> = {
  scan: "scan", pay: "money", services: "wallet", moments: "moments", channels: "channels", mini_programs: "miniapp", favorites: "star", cards: "ticket",
  stickers: "sticker", search: "search", chat: "message", add_friend: "userPlus", qr_code: "qrCode", labels: "tag", mark_read: "checks",
  wechat_settings: "gear", settings: "sliders", restart: "refresh", stop: "power",
};

/** More would push each other out of sight. */
const SHOWN = 6;

/** Those with new messages that came with a notification, in the order of WeChat's list. */
export const unreadOf = (all: Conversation[]) => all.filter((c) => c.unread > 0 && !c.isMuted);

/** How far the finger has to take the panel to close it. */
export const closes = (moved: number, width: number, ms: number) => moved < -width / 3 || (moved < -24 && moved / Math.max(ms, 1) < -0.5);

/** The page as a panel that comes from the left edge over WeChat. */
export function Panel({ dialog }: { dialog: DialogContent }) {
  const { store } = useApp();
  const [leaving, leave] = useLeave(store.close, 200);
  const panel = useRef<HTMLDivElement>(null);
  const drag = useDrag(panel, leave);
  useLayer(leave);
  useEffect(() => panel.current?.focus(), []);
  const answer = (chosen: number[], peers: string[]) => void store.answer({ button: null, chosen, typed: "", peers }).then((done) => done && leave());
  return (
    <div className="aside" onClick={(e) => e.target === e.currentTarget && leave()}>
      <div className="panel" role="dialog" aria-modal="true" aria-label={dialog.title} tabIndex={-1} ref={panel} data-leaving={leaving || undefined} {...drag}>
        <Header />
        <div className="places">
          {dialog.items.map((item, i) => (
            <button key={i} type="button" data-press onClick={() => answer([i], [])}><Icon name={ICONS[dialog.panel!.icons[i]!] ?? "apps"} size={26} />{item}</button>
          ))}
        </div>
        <Unread onOpen={(id) => answer([], [id])} />
      </div>
    </div>
  );
}

/** The panel goes with a finger that moves to the left; what was under it gets no tap then. */
function useDrag(panel: { current: HTMLDivElement | null }, leave: () => void) {
  const from = useRef<{ x: number; y: number; time: number; isMoving: boolean } | null>(null);
  const move = (x: number) => { panel.current!.style.transform = x < 0 ? `translateX(${x}px)` : ""; };
  const end = (e: PointerEvent) => {
    const start = from.current;
    from.current = null;
    if (!start?.isMoving) return;
    move(0);
    if (closes(e.clientX - start.x, panel.current!.offsetWidth, e.timeStamp - start.time)) leave();
  };
  return {
    onPointerDown: (e: PointerEvent) => { from.current = { x: e.clientX, y: e.clientY, time: e.timeStamp, isMoving: false }; },
    onPointerMove: (e: PointerEvent) => {
      const start = from.current;
      if (!start) return;
      const x = e.clientX - start.x;
      if (!start.isMoving && x < -12 && Math.abs(x) > 2 * Math.abs(e.clientY - start.y)) {
        start.isMoving = true;
        panel.current!.setPointerCapture(e.pointerId);
      }
      if (start.isMoving) move(x);
    },
    onPointerUp: end,
    onPointerCancel: end,
  };
}

/** The date, which changes with each minute. */
function useNow() {
  const [now, setNow] = useState(() => new Date());
  useEffect(() => {
    const timer = setTimeout(() => setNow(new Date()), 60_000 - (Date.now() % 60_000) + 20);
    return () => clearTimeout(timer);
  }, [now]);
  return now;
}

const rgb = (c: Rgb) => `rgb(${c.join(" ")})`;

/** The sky as it is now, with the sun or the moon where it stands at this hour and the moon in its phase. */
function Header() {
  const { state, store } = useApp();
  const now = useNow();
  const sky = skyAt(now.getHours() * 60 + now.getMinutes());
  const { account, settings } = state;
  useEffect(() => void store.loadAccount(), [store]);
  const locale = { system: navigator.language, "zh-Hans": "zh-CN", "zh-Hant": "zh-TW", en: "en" }[settings?.language ?? "system"];
  const lunar = useMemo(() => (locale.startsWith("zh") ? lunarDate(now, locale) : null), [now, locale]);
  const time = [now.getHours(), now.getMinutes()].map((n) => String(n).padStart(2, "0")).join(":");
  return (
    <header className="sky" data-night={!sky.isDay || undefined} style={{ background: `linear-gradient(${rgb(sky.top)}, ${rgb(sky.horizon)})` }}>
      {/* From one side of the hills to the other. */}
      <div className="orbit" style={{ transform: `rotate(${(sky.way - 0.5) * 124}deg)` }} aria-hidden="true">
        {sky.isDay ? <i className="sun" /> : <svg className="moon" viewBox="-17 -17 34 34"><circle r="16" /><path d={moonPath(moonAge(now.getTime()), 16)} /></svg>}
      </div>
      <svg className="hills" viewBox="0 0 340 64" preserveAspectRatio="none" aria-hidden="true">
        <path d="M0,30C50,2 92,8 148,30S262,46 340,12V64H0Z" /><path d="M0,54C64,58 104,30 176,36S284,62 340,42V64H0Z" />
      </svg>
      {account?.nick && <p className="who"><Avatar name={account.nick} src={account.avatar} />{account.nick}</p>}
      <time>{time}</time>
      <p>{new Intl.DateTimeFormat(locale, { month: "long", day: "numeric", weekday: "long" }).format(now)}</p>
      {lunar && <p>{lunar}</p>}
    </header>
  );
}

/** Null until they are known; they are only shown, so a failure is not worth a message. */
function Unread({ onOpen }: { onOpen(id: string): void }) {
  const { store, t } = useApp();
  const [unread, setUnread] = useState<Conversation[] | null>(null);
  const [hasPictures, setHasPictures] = useState(false);
  const picture = usePictures();
  useEffect(() => {
    void store.loadConversations().then((all) => {
      const found = unreadOf(all);
      setUnread(found);
      // The module takes the addresses of the pictures from the lists of contacts.
      if (found.length > 0) return store.loadPeers().then(() => setHasPictures(true));
    }).catch(() => undefined);
  }, [store]);
  if (!unread) return null;
  if (unread.length === 0) return <p className="nk-hint">{t("web_panel_read")}</p>;
  return (
    <>
      <Group title={t("web_panel_unread")}>
        {unread.slice(0, SHOWN).map(({ peer, name, unread: count }) => (
          <Row
            key={peer.id} title={name} icon={picture({ id: peer.id, name, kind: kindOf(peer.id), known: hasPictures })}
            tail={<span className="count">{count > 99 ? "99+" : count}</span>} onClick={() => onOpen(peer.id)}
          />
        ))}
      </Group>
      {unread.length > SHOWN && <p className="nk-hint">{t("web_panel_more", unread.length - SHOWN)}</p>}
    </>
  );
}
