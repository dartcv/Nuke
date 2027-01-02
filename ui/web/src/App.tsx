import { Component, type ReactNode, StrictMode, useEffect, useMemo, useState, useSyncExternalStore } from "react";
import { createRoot } from "react-dom/client";
import type { Bridge } from "./bridge/client";
import { AppContext, useApp } from "./context";
import { Panel } from "./components/Panel";
import { Question } from "./components/Question";
import { Restart } from "./components/Restart";
import { Tray } from "./components/Tray";
import { Welcome } from "./components/Welcome";
import { translator } from "./i18n/i18n";
import { accentVars, installPress, LayerContext, Page, Pages, Wallpaper } from "./nukeui";
import { About } from "./pages/About";
import { Category } from "./pages/Category";
import { Device } from "./pages/Device";
import { Diagnostics } from "./pages/Diagnostics";
import { Home } from "./pages/Home";
import { Mcp } from "./pages/Mcp";
import { Requests } from "./pages/Requests";
import { Settings } from "./pages/Settings";
import { Standalone } from "./pages/Standalone";
import { describe, Store } from "./state";
import "./app.css";

const PAGES: Record<string, (props: { back(): void }) => ReactNode> = { device: Device, diagnostics: Diagnostics, mcp: Mcp, requests: Requests, settings: Settings, about: About };

function Shell() {
  const { state, store } = useApp();
  // Decided when the page opens: clearing the data does not bring it up at once.
  const [welcome, setWelcome] = useState(state.settings?.welcomed === false);
  if (state.mode === "standalone") return <Standalone />;
  if (state.dialog?.tray) return <Tray kind={state.dialog.tray} title={state.dialog.title} />;
  if (state.dialog) return state.dialog.panel ? <Panel dialog={state.dialog} /> : <Question dialog={state.dialog} />;
  if (state.mode === "welcome") return <Welcome onClose={() => void store.finishWelcome()} />;
  const welcomed = () => {
    setWelcome(false);
    void store.finishWelcome();
  };
  return (
    <>
      <Pages home={(open) => <Home open={open} />}>
        {(page, back) => {
          const Known = PAGES[page];
          return Known ? <Known back={back} /> : <Category id={page.replace("category:", "")} back={back} />;
        }}
      </Pages>
      {welcome && <Welcome onClose={welcomed} />}
      {state.leaving && <Restart leaving onClose={() => void store.close()} />}
    </>
  );
}

function Notice() {
  const { state, store, t } = useApp();
  const notice = state.notice;
  useEffect(() => {
    if (!notice) return;
    const timer = setTimeout(store.dismissNotice, notice.kind === "error" || notice.detail ? 6000 : 2500);
    return () => clearTimeout(timer);
  }, [notice, store]);
  if (!notice) return null;
  return (
    <div className="nk-toast" role="status">
      <button type="button" data-press onClick={store.dismissNotice}>
        {t(notice.key)}
        {notice.detail && <span className="nk-code">{notice.detail}</span>}
      </button>
    </div>
  );
}

function Failed({ error }: { error: string }) {
  const { store, t } = useApp();
  return <Page title="" back={store.close} backLabel={t("web_close")}><pre className="nk-code">{error}</pre></Page>;
}

/** A defect in a page shows its error instead of an empty screen. */
class Boundary extends Component<{ children: ReactNode }, { error: string | null }> {
  override state = { error: null };
  static getDerivedStateFromError = (e: unknown) => ({ error: describe(e) });
  override render() {
    return this.state.error === null ? this.props.children : <Failed error={this.state.error} />;
  }
}

function App({ store }: { store: Store }) {
  const state = useSyncExternalStore(store.subscribe, store.get);
  const t = useMemo(() => translator(state.strings), [state.strings]);
  const context = useMemo(() => ({ state, store, t }), [state, store, t]);
  useEffect(() => {
    const root = document.documentElement;
    root.dataset.theme = state.theme;
    for (const side of ["top", "right", "bottom", "left"] as const) root.style.setProperty(`--inset-${side}`, `${state.insets[side] ?? 0}px`);
    // The keyboard arrives as a bottom inset; keep the field being edited above it.
    const field = document.activeElement;
    if (field instanceof HTMLInputElement || field instanceof HTMLTextAreaElement) field.scrollIntoView({ block: "nearest" });
  }, [state.theme, state.insets]);
  const { settings, background } = state;
  const accent = settings?.accent ?? null;
  useEffect(() => {
    const vars = accentVars(accent, state.theme);
    const { style } = document.documentElement;
    for (const [name, value] of Object.entries(vars)) style.setProperty(name, value);
    return () => Object.keys(vars).forEach((name) => style.removeProperty(name));
  }, [accent, state.theme]);
  const cards = background !== null && settings ? { blur: settings.cardBlur, opacity: settings.cardOpacity } : null;
  useEffect(() => {
    const root = document.documentElement;
    if (!cards) return void delete root.dataset.wallpaper;
    root.dataset.wallpaper = cards.blur ? "blur" : "plain";
    root.style.setProperty("--card-opacity", String(cards.opacity / 100));
  }, [cards?.blur, cards?.opacity, cards === null]);
  return (
    <AppContext value={context}><LayerContext value={store.pushLayer}>
      {background !== null && settings && <Wallpaper src={background} blur={settings.backgroundBlur} dim={settings.backgroundDim / 100} />}
      {state.phase === "ready" && <Boundary><Shell /></Boundary>}
      {/* Without ui.init there are no strings, so only the technical text can be shown; back still closes the page. */}
      {state.phase === "failed" && <Failed error={state.error} />}
      <Notice />
    </LayerContext></AppContext>
  );
}

export function mount(bridge: Bridge) {
  const store = new Store(bridge);
  installPress(document, store.vibrate);
  createRoot(document.getElementById("root")!).render(<StrictMode><App store={store} /></StrictMode>);
  void store.start();
}
