import { beforeEach, expect, test } from "vitest";
import { type Bridge, BridgeFailure } from "./bridge/client";
import type { Feature } from "./bridge/protocol";
import { Store } from "./state";

const feature = (patch: Partial<Feature> = {}): Feature => ({
  id: "misc.x", category: "other", hotToggle: true, status: "DISABLED", enabled: false, installed: false, restartRequired: false, hasRecords: false,
  options: [{ key: "count", kind: "int", default: 3, value: 3, min: 1, max: 10 }], reasons: [], ...patch,
});

let calls: { id: string; input: unknown; resolve(v: unknown): void; reject(e: Error): void }[];
let listeners: Record<string, (p: unknown) => void>;
let told: unknown[];
let files: unknown[];
let init: () => Promise<unknown>;
let closed: number;
let store: Store;

const settle = async () => { for (let i = 0; i < 10; i++) await Promise.resolve(); };
const take = (id: string) => {
  const i = calls.findIndex((c) => c.id === id);
  if (i < 0) throw new Error(`no call to ${id}: ${calls.map((c) => c.id)}`);
  return calls.splice(i, 1)[0]!;
};

let pick: () => Promise<null>;
let answer: (params: unknown) => Promise<null>;

beforeEach(async () => {
  pick = async () => null;
  calls = []; told = []; files = []; listeners = {}; closed = 0;
  init = async () => ({ mode: "host", info: { buildId: "b" }, language: "system", strings: { app_name: "A" }, theme: "dark", insets: { top: 5 } });
  const bridge = {
    call: (method: string, params: { id: string; input: unknown }) => {
      if (method === "ui.init") return init();
      if (method === "ui.pickPicture") return pick();
      if (method === "ui.pickFile") { files.push(params); return Promise.resolve(null); }
      if (method === "ui.close") { closed++; return Promise.resolve(null); }
      if (method === "ui.answer") return answer(params);
      return new Promise((resolve, reject) => calls.push({ id: params.id, input: params.input, resolve, reject }));
    },
    tell: (method: string, params: unknown) => told.push([method, params]),
    on: (m: string, f: (p: unknown) => void) => { listeners[m] = f; return () => {}; },
  } as unknown as Bridge;
  store = new Store(bridge);
});

const capability = (available: boolean) => ({ id: "message.send", kind: "CAPABILITY", risk: "WRITE", available, pending: false, reasons: [] });
const queries = (state = "IDLE") => ({ identity: "id", total: 1, ok: 1, pending: 0, restartRequired: false, failed: [], scan: { state, done: 0, total: 0, error: null } });

const account = { uid: "10001", nick: "N", avatar: null };

async function ready(f = feature()) {
  const started = store.start();
  await settle();
  take("module.features.list").resolve({ features: [f] });
  take("module.diagnostics.get").resolve({ failures: [], safeMode: false, safeModeNextStart: false });
  take("module.settings.get").resolve({ language: "system", developerMode: false });
  take("module.queries.get").resolve(queries());
  take("module.capabilities.list").resolve({ capabilities: [capability(true)] });
  take("module.account.get").resolve(account);
  await started;
}
const current = () => store.get().features![0]!;

test("start loads everything", async () => {
  await ready();
  expect(store.get()).toMatchObject({ phase: "ready", theme: "dark", insets: { top: 5 } });
});

test("a button of a feature that does not run says why", async () => {
  await ready();
  const done = store.runAction("misc.x", "clean");
  await settle();
  const call = take("module.features.run");
  expect(call.input).toEqual({ id: "misc.x", key: "clean" });
  call.reject(new BridgeFailure("UNAVAILABLE", "misc.x is not running"));
  await done;
  expect(store.get().notice).toMatchObject({ kind: "error", detail: "UNAVAILABLE: misc.x is not running" });
});

test("an account that cannot be read is no error", async () => {
  await ready();
  expect(store.get().account).toEqual(account);
  void store.reload();
  await settle();
  take("module.account.get").reject(new BridgeFailure("INTERNAL", "boom"));
  await settle();
  expect(store.get()).toMatchObject({ account: null, notice: null });
});

test("the picture behind the page is loaded once, and goes when it is gone", async () => {
  const load = async (hasBackground: boolean) => {
    listeners["config.changed"]!({});
    await settle();
    take("module.features.list").resolve({ features: [feature()] });
    take("module.settings.get").resolve({ language: "system", hasBackground });
    await settle();
  };
  await ready();
  expect(calls).toHaveLength(0);
  await load(true);
  take("module.background.get").resolve({ data: "data:a" });
  await settle();
  expect(store.get().background).toBe("data:a");
  await load(true);
  expect(calls).toHaveLength(0);
  await load(false);
  expect(store.get().background).toBeNull();
});

test("a picture is set, kept when another one fails, and taken away", async () => {
  await ready();
  const set = async (data: string | null, answer: (call: (typeof calls)[0]) => void) => {
    void store.setBackground(data);
    const call = take("module.background.set");
    expect(call.input).toEqual({ data });
    answer(call);
    await settle();
  };
  await set("data:a", (c) => c.resolve({}));
  expect(store.get()).toMatchObject({ background: "data:a", settings: { hasBackground: true } });
  await set("data:b", (c) => c.reject(new BridgeFailure("INVALID_ARGUMENT", "too large")));
  expect(store.get()).toMatchObject({ background: "data:a", notice: { kind: "error" } });
  await set(null, (c) => c.resolve({}));
  expect(store.get()).toMatchObject({ background: null, settings: { hasBackground: false } });
});

test("a file that is chosen shows once it is stored, and a failure is told", async () => {
  await ready();
  const option = { key: "font", kind: "file" as const, default: "", value: "", accept: "*/*", maxBytes: 9, side: 0 };
  void store.chooseFile("misc.x", option);
  await settle();
  expect(files).toEqual([{ id: "misc.x", key: "font", type: "*/*", maxBytes: 9, side: 0 }]);
  listeners["ui.filePicked"]!({});
  await settle();
  take("module.features.list").resolve({ features: [feature({ options: [{ ...option, value: "font-1/a.ttf" }] })] });
  await settle();
  expect(current().options[0]!.value).toBe("font-1/a.ttf");
  void store.chooseFile("misc.x", option);
  await settle();
  listeners["ui.filePicked"]!({ error: "Larger than 9 KiB" });
  await settle();
  expect(calls).toEqual([]);
  expect(store.get().notice).toMatchObject({ kind: "error", detail: "INTERNAL: Larger than 9 KiB" });
  void store.removeFile("misc.x", "font");
  await settle();
  take("module.options.set_file").resolve(feature({ options: [option] }));
  await settle();
  expect(current().options[0]!.value).toBe("");
});

test("choosing no picture changes nothing", async () => {
  await ready();
  void store.chooseBackground(100);
  await settle();
  listeners["ui.picturePicked"]!({});
  await settle();
  expect(calls).toHaveLength(0);
  void store.chooseBackground(100);
  await settle();
  listeners["ui.picturePicked"]!({ data: "data:a" });
  await settle();
  expect(take("module.background.set").input).toEqual({ data: "data:a" });
});

test("what is dragged shows at once and is not stored", async () => {
  await ready();
  store.preview({ cardOpacity: 50 });
  expect(store.get().settings).toMatchObject({ language: "system", cardOpacity: 50 });
  expect(calls).toHaveLength(0);
});

test("a click vibrates only if the user wants it", async () => {
  store.vibrate(false);
  await ready();
  store.vibrate(false);
  expect(told).toEqual([]);
  void store.setSettings({ haptics: true });
  await settle();
  const { input, resolve } = take("module.settings.set");
  expect(input).toEqual({ haptics: true });
  resolve({ language: "system", developerMode: false, haptics: true });
  await settle();
  store.vibrate(true);
  expect(told).toEqual([["ui.haptic", { toggle: true }]]);
});

test("a failed init is shown", async () => {
  init = () => Promise.reject(new BridgeFailure("TIMEOUT", "No answer"));
  await store.start();
  expect(store.get()).toMatchObject({ phase: "failed", error: "TIMEOUT: No answer" });
});

test("a switch shows at once and ends with the stored state", async () => {
  await ready();
  store.setEnabled("misc.x", true);
  expect(current().enabled).toBe(true);
  await settle();
  take("module.features.set").resolve(feature({ enabled: true, installed: true, status: "AVAILABLE" }));
  await settle();
  expect(current().installed).toBe(true);
});

test("fast switching runs in order and the last one wins", async () => {
  await ready();
  store.setEnabled("misc.x", true);
  store.setEnabled("misc.x", false);
  await settle();
  expect(calls.length).toBe(1);
  take("module.features.set").resolve(feature({ enabled: true }));
  await settle();
  expect(current().enabled).toBe(false);
  expect(take("module.features.set").input).toEqual({ id: "misc.x", enabled: false });
});

test("a failed change goes back to the stored state and says so", async () => {
  await ready();
  store.setOption("misc.x", "count", 7);
  expect(current().options[0]!.value).toBe(7);
  await settle();
  take("module.options.set").reject(new BridgeFailure("INVALID_ARGUMENT", "bad"));
  await settle();
  take("module.features.list").resolve({ features: [feature()] });
  await settle();
  expect(current().options[0]!.value).toBe(3);
  expect(store.get().notice).toMatchObject({ kind: "error", detail: "INVALID_ARGUMENT: bad" });
});

test("a refresh does not undo a pending change", async () => {
  await ready();
  store.setEnabled("misc.x", true);
  await settle();
  listeners["config.changed"]!({});
  await settle();
  take("module.features.list").resolve({ features: [feature()] });
  await settle();
  expect(current().enabled).toBe(true);
});

test("a language change reloads the strings", async () => {
  await ready();
  init = async () => ({ mode: "host", info: {}, language: "zh-Hant", strings: { app_name: "B" }, theme: "light", insets: {} });
  listeners["i18n.changed"]!({});
  await settle();
  expect(store.get().strings.app_name).toBe("B");
  listeners["ui.themeChanged"]!({ theme: "light" });
  expect(store.get().theme).toBe("light");
});

test("back closes the newest layer, then the page", async () => {
  await ready();
  const open = ["page", "dialog"];
  for (const name of [...open]) {
    const off = store.pushLayer(() => { open.splice(open.indexOf(name), 1); off(); });
  }
  listeners["ui.back"]!({});
  expect([open, closed]).toEqual([["page"], 0]);
  listeners["ui.back"]!({});
  expect([open, closed]).toEqual([[], 0]);
  listeners["ui.back"]!({});
  expect(closed).toBe(1);
});

test("the module's own app loads nothing from the host", async () => {
  init = async () => ({ mode: "standalone", info: {}, language: "system", strings: {}, theme: "light", insets: {} });
  const starting = store.start();
  await settle();
  take("module.settings.get").resolve({ theme: "dark", hasBackground: false });
  take("app.status.get").resolve({ state: "NONE", iconShown: true });
  await starting;
  expect(store.get()).toMatchObject({ phase: "ready", settings: { theme: "dark" }, app: { state: "NONE" } });
  expect(calls).toEqual([]);
  listeners["config.changed"]!({});
  await settle();
  take("module.settings.get").resolve({ theme: "light", hasBackground: false });
  expect(calls).toEqual([]);
  listeners["status.changed"]!({});
  await settle();
  take("app.status.get").resolve({ state: "ACTIVE", iconShown: true });
  await settle();
  expect(store.get().app).toMatchObject({ state: "ACTIVE" });
  const opening = store.openHost();
  await settle();
  take("app.open_host").reject(new BridgeFailure("NOT_FOUND", "x"));
  await opening;
  expect(store.get().notice).toMatchObject({ key: "web_host_missing" });
});

test("the first-start welcome loads only the settings and closes after it is answered", async () => {
  init = async () => ({ mode: "welcome", info: {}, language: "system", strings: {}, theme: "light", insets: {} });
  const starting = store.start();
  await settle();
  take("module.settings.get").resolve({ welcomed: false, hasBackground: true });
  await starting;
  expect(store.get()).toMatchObject({ phase: "ready", mode: "welcome", settings: { welcomed: false }, background: null });
  expect(calls).toEqual([]);
  listeners["queries.changed"]!({});
  await settle();
  expect(calls).toEqual([]);
  const finishing = store.finishWelcome();
  await settle();
  take("module.settings.set").resolve({ welcomed: true, hasBackground: false });
  await finishing;
  expect(store.get().settings?.welcomed).toBe(true);
  expect(closed).toBe(1);
});

test("a dialog loads no more than the look, follows its text and gives one answer", async () => {
  const dialog = { title: "T", text: "10", items: ["a"], limit: 0, sections: [], note: "", buttons: [] };
  init = async () => ({ mode: "dialog", info: {}, language: "system", strings: {}, theme: "light", insets: {}, dialog });
  const starting = store.start();
  await settle();
  take("module.settings.get").resolve({ accent: "#123456", hasBackground: true });
  await starting;
  expect(store.get()).toMatchObject({ phase: "ready", dialog, settings: { accent: "#123456" } });
  listeners["ui.dialogText"]!({ text: "9" });
  listeners["ui.dialogProgress"]!({ progress: 0.5 });
  listeners["queries.changed"]!({});
  await settle();
  expect(store.get().dialog).toEqual({ ...dialog, text: "9", progress: 0.5 });
  expect(calls).toEqual([]);
  const answers: unknown[] = [];
  answer = async (params) => (answers.push(params), null);
  const tap = { button: null, chosen: [0], typed: "", peers: [] };
  expect(await store.answer(tap)).toBe(true);
  expect(answers).toEqual([tap]);
  answer = async () => { throw new BridgeFailure("INTERNAL", "x"); };
  expect(await store.answer({ ...tap, button: 0 })).toBe(false);
  expect(store.get().notice).toMatchObject({ kind: "error" });
  store.close();
  expect([store.get().leaving, closed]).toEqual([false, 1]);
});

test("leaving asks about a restart that is new, and only once", async () => {
  await ready(feature({ hotToggle: false, restartRequired: true }));
  store.close();
  expect([store.get().leaving, closed]).toEqual([false, 1]);
  await ready(feature({ hotToggle: false }));
  store.setEnabled("misc.x", true);
  await settle();
  store.close();
  // What is under way decides whether there is something to ask.
  expect([store.get().leaving, closed]).toEqual([false, 1]);
  take("module.features.set").resolve(feature({ enabled: true, restartRequired: true }));
  await settle();
  expect([store.get().leaving, closed]).toEqual([true, 1]);
  store.close();
  expect(closed).toBe(2);
});

test("leaving asks after a change of an option, although nothing waits for a restart", async () => {
  const option = (value: number) => feature().options.map((o) => ({ ...o, value }) as typeof o);
  await ready();
  store.setOption("misc.x", "count", 5);
  await settle();
  take("module.options.set").resolve(feature({ options: option(5) }));
  await settle();
  store.close();
  expect([store.get().leaving, closed]).toEqual([true, 0]);
  store.close();
  expect(closed).toBe(1);
});

test("a change that was taken back is none", async () => {
  await ready();
  for (const enabled of [true, false]) {
    store.setEnabled("misc.x", enabled);
    await settle();
    take("module.features.set").resolve(feature({ enabled }));
    await settle();
  }
  store.close();
  expect([store.get().leaving, closed]).toEqual([false, 1]);
});

test("the look needs no restart, and a change that was not stored neither", async () => {
  await ready();
  void store.setSettings({ theme: "dark" });
  await settle();
  take("module.settings.set").resolve({ language: "system", theme: "dark" });
  store.setEnabled("misc.x", true);
  await settle();
  take("module.features.set").reject(new BridgeFailure("INTERNAL", "disk full"));
  await settle();
  take("module.features.list").resolve({ features: [feature()] });
  await settle();
  store.close();
  expect([store.get().leaving, closed]).toEqual([false, 1]);
});

test("safe mode for the next start is worth the question, too", async () => {
  await ready();
  void store.setSafeMode(true);
  await settle();
  take("module.safe_mode.set").resolve({});
  await settle();
  take("module.diagnostics.get").resolve({ failures: [], safeMode: false, safeModeNextStart: true });
  await settle();
  store.close();
  expect([store.get().leaving, closed]).toEqual([true, 0]);
});

test("closing waits for changes besides those of features, too", async () => {
  await ready();
  void store.setSafeMode(true);
  await settle();
  store.close();
  // Closing ends the bridge, and what it has not done yet is never done.
  expect([store.get().leaving, closed]).toEqual([false, 0]);
  take("module.safe_mode.set").resolve({});
  await settle();
  take("module.diagnostics.get").resolve({ failures: [], safeMode: false, safeModeNextStart: true });
  await settle();
  expect([store.get().leaving, closed]).toEqual([true, 0]);

  await ready();
  void store.setSettings({ theme: "dark" });
  await settle();
  store.close();
  expect(closed).toBe(0);
  take("module.settings.set").reject(new BridgeFailure("INTERNAL", "disk full"));
  await settle();
  expect(closed).toBe(1);
});

test("a template shows what it switched on", async () => {
  await ready();
  void store.applyTemplate("essentials");
  await settle();
  const apply = take("module.templates.apply");
  expect(apply.input).toEqual({ id: "essentials" });
  apply.resolve({});
  await settle();
  take("module.features.list").resolve({ features: [feature({ enabled: true })] });
  await settle();
  expect(current().enabled).toBe(true);
});

test("one raw request at a time", async () => {
  await ready();
  const request = { uri: "/cgi-bin/x", cgi: 7, body: "EAc=", cmdId: 0, respCmdId: 0 };
  const first = store.sendRequest(request);
  await settle();
  expect(store.get().sending).toBe(true);
  expect(await store.sendRequest(request)).toBeNull();
  expect(calls.map((c) => c.id)).toEqual(["protocol.cgi_send"]);
  const sent = take("protocol.cgi_send");
  expect(sent.input).toEqual(request);
  sent.reject(new BridgeFailure("TIMEOUT", "no answer"));
  expect(await first).toBe("TIMEOUT: no answer");
  expect(store.get()).toMatchObject({ sending: false, notice: null });
});

const mcp = (patch = {}) => ({ enabled: false, running: false, error: null, port: 8723, lan: false, addresses: [], safeMode: false, damaged: false, destructive: [], tokens: [], ...patch });

test("the MCP server is loaded when it is needed", async () => {
  await ready();
  expect(calls).toHaveLength(0);
  void store.loadMcp();
  await settle();
  take("module.mcp.get").resolve(mcp());
  await settle();
  expect(store.get().mcp).toMatchObject({ port: 8723 });
  void store.setMcp({ enabled: true });
  await settle();
  const set = take("module.mcp.set");
  expect(set.input).toEqual({ enabled: true });
  set.resolve(mcp({ enabled: true, running: true }));
  await settle();
  expect(store.get().mcp).toMatchObject({ running: true });
});

test("a new token gives its secret once", async () => {
  await ready();
  const spec = { name: "pc", scopes: ["READ" as const], peers: null, messageEvents: false, expiresAt: null };
  const made = store.createToken(spec);
  await settle();
  take("module.mcp.tokens.create").resolve({ id: "t", secret: "nuke_t_1" });
  await settle();
  take("module.mcp.get").reject(new BridgeFailure("INTERNAL", "boom"));
  expect(await made).toBe("nuke_t_1");
  expect(JSON.stringify(store.get())).not.toContain("nuke_t_1");
  const failed = store.createToken(spec);
  await settle();
  take("module.mcp.tokens.create").reject(new BridgeFailure("INTERNAL", "full"));
  expect(await failed).toBe(null);
  expect(store.get().notice).toMatchObject({ kind: "error" });
});

test("revoking shows what is left", async () => {
  await ready();
  const done = store.revokeToken("t");
  await settle();
  expect(take("module.mcp.tokens.revoke").input).toEqual({ id: "t" });
  void done;
  const all = store.revokeToken(null);
  await settle();
  take("module.mcp.tokens.revoke_all").resolve({});
  await settle();
  take("module.mcp.get").resolve(mcp());
  expect(await all).toBe(true);
  expect(store.get().mcp).toMatchObject({ tokens: [] });
});

test("one failing part does not hide the others", async () => {
  const started = store.start();
  await settle();
  take("module.features.list").reject(new BridgeFailure("INTERNAL", "boom"));
  take("module.diagnostics.get").resolve({ failures: [], safeMode: false, safeModeNextStart: false });
  take("module.settings.get").resolve({ language: "system", developerMode: false });
  take("module.queries.get").resolve(queries());
  take("module.capabilities.list").resolve({ capabilities: [capability(true)] });
  take("module.account.get").resolve(account);
  await started;
  expect(store.get()).toMatchObject({ phase: "ready", features: null, diagnostics: { safeMode: false } });
  expect(store.get().notice).toMatchObject({ kind: "error", detail: "INTERNAL: boom" });
  void store.reload();
  await settle();
  take("module.features.list").resolve({ features: [feature()] });
  await settle();
  expect(store.get().features).toHaveLength(1);
});

test("closing waits for a save that is under way, but not for ever", async () => {
  await ready();
  store.setEnabled("misc.x", true);
  store.close();
  await settle();
  expect([store.get().leaving, closed]).toEqual([false, 0]);
  take("module.features.set").resolve(feature({ enabled: true }));
  await settle();
  expect([store.get().leaving, closed]).toEqual([true, 0]);
  store.close();
  expect(closed).toBe(1);
  store.setEnabled("misc.x", false);
  store.close();
  await new Promise((done) => setTimeout(done, 1100));
  expect(closed).toBe(2);
});

test("clearing the data reloads everything", async () => {
  await ready();
  void store.clearData();
  await settle();
  take("module.data.clear").resolve({});
  await settle();
  expect(calls.map((c) => c.id).sort()).toEqual(["module.account.get", "module.capabilities.list", "module.diagnostics.get", "module.features.list", "module.queries.get", "module.settings.get"]);
});

test("scan progress is followed without piling up requests", async () => {
  await ready();
  for (let i = 0; i < 5; i++) listeners["queries.changed"]!({});
  await settle();
  expect(calls).toHaveLength(1);
  take("module.queries.get").resolve(queries("RUNNING"));
  await settle();
  expect(calls.map((c) => c.id)).toEqual(["module.queries.get"]);
  take("module.queries.get").resolve(queries("FINISHED"));
  await settle();
  expect(calls.map((c) => c.id).sort()).toEqual(["module.capabilities.list", "module.diagnostics.get", "module.features.list"]);
  take("module.capabilities.list").resolve({ capabilities: [capability(false)] });
  take("module.features.list").resolve({ features: [feature({ status: "LOCKED_QUERY" })] });
  take("module.diagnostics.get").resolve({ failures: [], safeMode: false, safeModeNextStart: false });
  await settle();
  expect(store.get().capabilities![0]!.available).toBe(false);
  expect([current().status, store.get().queries?.scan.state, calls.length]).toEqual(["LOCKED_QUERY", "FINISHED", 0]);
});

test("the first scan tells whose account it is", async () => {
  await ready();
  void store.reload();
  await settle();
  take("module.account.get").resolve({ uid: null, nick: null, avatar: null });
  calls.length = 0;
  listeners["queries.changed"]!({});
  await settle();
  take("module.queries.get").resolve(queries("FINISHED"));
  await settle();
  take("module.account.get").resolve(account);
  await settle();
  expect(store.get().account).toEqual(account);
});

test("a saved report says where it is, a failed one why", async () => {
  await ready();
  const saved = store.exportReport();
  take("module.diagnostics.export").resolve({ place: "Download/Nuke/x.zip" });
  expect(await saved).toBe(true);
  expect(store.get().notice).toEqual({ kind: "info", key: "web_report_saved", detail: "Download/Nuke/x.zip" });
  const failed = store.exportReport();
  take("module.diagnostics.export").reject(new BridgeFailure("INTERNAL", "no room"));
  expect(await failed).toBe(false);
  expect(store.get().notice).toMatchObject({ kind: "error", key: "web_action_failed" });
});

test("a picture is waited for", async () => {
  await ready();
  const picked = store.pickPicture(512);
  listeners["ui.picturePicked"]!({ data: "data:image/png,x" });
  expect(await picked).toBe("data:image/png,x");
  const none = store.pickPicture(512);
  listeners["ui.picturePicked"]!({});
  expect(await none).toBeNull();
  const broken = store.pickPicture(512);
  listeners["ui.picturePicked"]!({ error: "no picture" });
  await expect(broken).rejects.toThrow("no picture");
  pick = () => Promise.reject(new BridgeFailure("TIMEOUT", "late"));
  await expect(store.pickPicture(512)).rejects.toThrow("late");
});
