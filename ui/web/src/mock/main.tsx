import strings from "virtual:strings";
import { mount } from "../App";
import { BridgeFailure, type Bridge } from "../bridge/client";
import { mockTray } from "./tray";
import type { AppStatus, Capability, DialogContent, Diagnostics, Endpoints, Feature, FeatureOption, Json, LockReason, McpState, PeerEntry, Queries, Settings } from "../bridge/protocol";

// A simulated module for `npm run dev`. The page looks as in WeChat after a scan that found everything. Query parameters: samples, which adds what the module
// has no example of by itself (every kind of option, every state, failures, sets of features); many, for about 200 features; theme=dark, lang=en, empty, fail, damaged, standalone,
// app=<state>, welcome, dev, alert, caution, and open=<text>|<text>…, which clicks the topmost button with each text in turn, or fills the field
// <label>=<value>; accent=rrggbb, and picture with blur, dim, card and cardblur for the look; dialog=ask, input, pin, forward, items, many or details for a dialog over WeChat.
const query = new URLSearchParams(location.search);
const samples = query.has("samples");
const listeners = new Map<string, (params: unknown) => void>();
const notify = (method: string, params: unknown = {}) => setTimeout(() => listeners.get(method)?.(params));

const state = (query.get("app") ?? "ACTIVE") as AppStatus["state"];
let app: AppStatus = { state, framework: state === "NONE" ? null : "LSPosed 2.1.0", api: state === "NONE" ? null : 102, iconShown: true };

const face = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 46 46"><rect width="46" height="46" fill="#7c8cff"/><circle cx="23" cy="18" r="8" fill="#fff"/><circle cx="23" cy="44" r="15" fill="#fff"/></svg>`;
const hills = `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 90 160"><defs><linearGradient id="a" x2="0" y2="1"><stop stop-color="#ff9a76"/><stop offset=".5" stop-color="#ffe3b0"/><stop offset="1" stop-color="#5aa9e6"/></linearGradient></defs><rect width="90" height="160" fill="url(#a)"/><circle cx="62" cy="38" r="12" fill="#fff"/><path d="M0 110 25 70 48 105 66 82 90 115V160H0Z" fill="#2d5f5d"/><path d="M0 130 30 108 60 132 90 118V160H0Z" fill="#17383a"/></svg>`;
const picture = `data:image/svg+xml,${encodeURIComponent(hills)}`;
const avatar = `data:image/svg+xml,${encodeURIComponent(face)}`;
const pictureOf = (id: string) => `data:image/svg+xml,${encodeURIComponent(face.replace("#7c8cff", `hsl(${[...id].reduce((sum, c) => sum * 7 + c.charCodeAt(0), 0) % 360},60%,60%)`))}`;

const peers: PeerEntry[] = [
  { id: "wxid_example1", name: "Alice", kind: "friend" }, { id: "wxid_example2", name: "Bob", kind: "friend" },
  ...Array.from({ length: query.has("many") ? 400 : 0 }, (_, i): PeerEntry => ({ id: `wxid_many${i}`, name: `Friend ${i}`, kind: "friend" })),
  { id: "12345678@chatroom", name: "Family", kind: "group" }, { id: "87654321@chatroom", name: "Climbing on Sunday", kind: "group" },
  { id: "gh_example1", name: "Evening News", kind: "official" },
];

const base = { hotToggle: true, status: "DISABLED" as const, enabled: false, installed: false, restartRequired: false, hasRecords: false, options: [] as FeatureOption[], reasons: [] as LockReason[] };
const chain: LockReason[] = [
  { kind: "QUERY", subjectId: "sample.Handler", detail: "DEPENDENCY_FAILED" }, { kind: "QUERY", subjectId: "sample.Repository", detail: "AMBIGUOUS: 3 matches" },
];
const sampleFeatures: Feature[] = [
  { ...base, id: "sample.options", category: "chat", status: "AVAILABLE", enabled: true, installed: true, hasRecords: true, options: [
    { key: "bool", kind: "bool", default: false, value: true },
    { key: "int", kind: "int", default: 3, value: 5, min: 0, max: 60 },
    { key: "string", kind: "string", default: "", value: "text", maxLength: 40 },
    { key: "secret", kind: "secret", default: "", value: "••••••••", maxLength: 40 },
    { key: "enum", kind: "enum", default: "ALL", value: "ALL", values: ["ALL", "SOME"] },
    { key: "enum_set", kind: "enum_set", default: [], value: ["RED"], values: ["RED", "GREEN", "BLUE"] },
    { key: "string_list", kind: "string_list", default: [], value: ["alpha", "beta"], maxItems: 5 },
    { key: "peer_list", kind: "peer_list", default: [], value: ["wxid_example1", "wxid_example9"], groups: true, official: true, maxItems: 50 },
    { key: "peer_numbers", kind: "peer_numbers", default: [], value: ["*=7", "wxid_example1=120"], groups: true, official: false, maxItems: 50, min: 0, max: 99999 },
    { key: "peer_groups", kind: "peer_groups", default: [], value: [{ name: "Climbing", peers: ["wxid_example1", "wxid_example2"], picture: "" }], groups: false, maxItems: 20, maxPeers: 100 },
    { key: "time", kind: "time", default: 0, value: 1350 },
    { key: "color", kind: "color", default: "", value: "#8007C160" },
    { key: "action", kind: "action", default: null, value: null },
  ] },
  { ...base, id: "sample.idle", category: "chat", options: [
    { key: "action", kind: "action", default: null, value: null },
    { key: "file", kind: "file", default: "", value: "", accept: "image/*", maxBytes: 8 << 20, side: 1024 },
    { key: "font", kind: "file", default: "", value: "font-1/LXGW WenKai GB Regular.ttf", accept: "*/*", maxBytes: 32 << 20, side: 0 },
  ] },
  { ...base, id: "sample.restart", category: "chat", hotToggle: false, status: "AVAILABLE", enabled: true, restartRequired: true },
  { ...base, id: "sample.pending", category: "other", status: "PENDING", enabled: true },
  { ...base, id: "sample.child_process", category: "other", status: "NOT_IN_PROCESS", enabled: true },
  { ...base, id: "sample.locked_query", category: "other", status: "LOCKED_QUERY", reasons: chain },
  { ...base, id: "sample.locked_dependency", category: "other", status: "LOCKED_DEPENDENCY", reasons: [{ kind: "CAPABILITY", subjectId: "message.send", detail: null }] },
  { ...base, id: "sample.locked_failure", category: "other", status: "LOCKED_FAILURE", enabled: true },
];
// As many as the largest categories may get, to see how the lists do.
const many = !query.has("many") ? [] : ["chat", "message", "media", "home", "contacts", "moments", "payment", "miniapp", "channels", "calls", "look", "automation", "other"]
  .flatMap((category) => Array.from({ length: 15 }, (_, i): Feature => ({ ...base, id: `many.${category}_${i + 1}`, category, enabled: i % 3 === 0, options: i % 2 ? [] : [{ key: "bool", kind: "bool", default: false, value: true }] })));
let features: Feature[] = query.has("empty") ? [] : [
  { ...base, id: "chat.rotate_avatars", category: "chat", options: [{ key: "turn_ms", kind: "int", default: 1000, value: 1000, min: 200, max: 60000 }] },
  { ...base, id: "contacts.local_avatars", category: "contacts", options: [
    { key: "pictures", kind: "peer_pictures", default: [], value: samples ? [{ peer: "wxid_example1", picture }, { peer: "wxid_example9", picture }] : [], groups: true, official: true, maxItems: 50 },
  ] },
  { ...base, id: "other.tablet_mode", category: "other", hotToggle: false },
  ...(samples ? sampleFeatures : []), ...many,
];

let queries: Queries = {
  identity: "3f9a1c5e7b2d4860", total: 12, ok: samples ? 10 : 12, pending: 0, restartRequired: samples, scan: { state: "IDLE", done: 0, total: 0, error: null },
  failed: samples ? [{ id: "sample.Handler", status: "DEPENDENCY_FAILED", reasons: chain }, { id: "sample.Repository", status: "AMBIGUOUS", reasons: chain.slice(1) }] : [],
};

const capability = (id: string, risk: Capability["risk"], kind: Capability["kind"] = "CAPABILITY"): Capability => ({ id, kind, risk, available: true, pending: false, reasons: [] });
const capabilities: Capability[] = [
  capability("account.get", "READ"),
  capability("contact.list_friends", "READ"),
  capability("group.list", "READ"),
  capability("message.received", "READ", "EVENT"),
  capability("message.send", "WRITE"),
  capability("protocol.cgi_send", "DESTRUCTIVE"),
  capability("protocol.proto_decode", "READ"),
  capability("protocol.proto_encode", "READ"),
  ...(samples ? [
    { ...capability("sample.locked", "WRITE"), available: false, reasons: [{ kind: "CAPABILITY", subjectId: "sample.locked", detail: "No handler in this process" }] },
    { ...capability("sample.pending", "WRITE"), available: false, pending: true, reasons: [{ kind: "CAPABILITY", subjectId: "sample.pending", detail: null }, { kind: "QUERY", subjectId: "sample.Handler", detail: "PENDING" }] },
  ] : []),
];

const welcomeOnly = query.get("mode") === "welcome" || query.has("welcomeOnly");
let settings: Settings = { language: (query.get("lang") ?? "system") as Settings["language"], developerMode: query.has("dev"), haptics: false,
  theme: (query.get("theme") ?? "light") as Settings["theme"], accent: query.get("accent") && `#${query.get("accent")}`, recentAccents: ["#123456", "#FEDCBA"],
  backgroundBlur: Number(query.get("blur") ?? 0), backgroundDim: Number(query.get("dim") ?? 0), cardOpacity: Number(query.get("card") ?? 100), cardBlur: query.has("cardblur"),
  welcomed: welcomeOnly ? false : !query.has("welcome"), hasBackground: query.has("picture") };
let diagnostics: Diagnostics = { safeMode: false, safeModeNextStart: false, failures: samples ? [{
  ownerType: "FEATURE", ownerId: "sample.locked_failure", phase: "BEFORE_CALLBACK", errorClass: "java.lang.NoSuchMethodError", message: "x",
  stackTrace: `java.lang.NoSuchMethodError: ${"com.example.VeryLongClassName".repeat(6)}\n${"\tat a.b.C.d(C.kt:1)\n".repeat(30)}`,
  timestamp: Date.now(), hostVersion: "8.0.81", process: "com.tencent.mm",
}] : [] };

const token = { allow: [], deny: [], callsPerMinute: 60, createdAt: Date.now(), valid: true, otherAccount: false };
let mcp: McpState = {
  enabled: true, running: true, error: null, port: 8723, lan: false, addresses: ["192.168.1.23"], safeMode: false, damaged: query.has("damaged"),
  destructive: [{ id: "protocol.cgi_send", allowed: false }],
  tokens: query.has("empty") ? [] : [
    { ...token, id: "a1", name: "Claude", scopes: ["READ", "WRITE"], peers: [{ type: "GROUP", id: "12345678@chatroom" }], messageEvents: true, expiresAt: null },
    { ...token, id: "b2", name: "Script", scopes: ["READ"], peers: null, messageEvents: false, expiresAt: 1, valid: false },
    { ...token, id: "c3", name: "Old phone", scopes: ["READ"], peers: null, messageEvents: false, expiresAt: null, otherAccount: true },
  ],
};

const change = (id: string, f: (x: Feature) => Feature) => {
  features = features.map((x) => (x.id === id ? f(x) : x));
  notify("config.changed");
  return features.find((x) => x.id === id)!;
};

const setValue = (id: string, key: string, value: Json) => change(id, (x) => ({ ...x, options: x.options.map((o) => (o.key === key ? { ...o, value } as FeatureOption : o)) }));

const endpoints: { [E in keyof Endpoints]: (input: Endpoints[E][0]) => Endpoints[E][1] } = {
  "module.info.get": () => ({ version: "2.0.0", buildId: "dev", buildType: "mock" }),
  "module.account.get": () => (query.has("empty") ? { uid: null, nick: null, avatar: null } : { uid: "wxid_example0", nick: "Nuke", avatar }),
  "module.peers.list": () => {
    if (query.has("empty")) throw new BridgeFailure("NOT_READY", "Nobody is logged in to WeChat");
    return { peers };
  },
  "conversation.list": () => ({
    conversations: query.has("empty") ? [] : peers.slice(0, 9).map(({ id, name }, i) => ({ peer: { type: "FRIEND", id }, name, unread: [3, 1, 128, 12, 0, 1, 2, 4, 1][i]!, isMuted: false })),
    total: peers.length,
  }),
  // Bob and every third of the many have none.
  "module.peers.pictures": ({ ids }) => ({ pictures: Object.fromEntries(ids.filter((id) => !/[2580]$/.test(id)).map((id) => [id, pictureOf(id)])) }),
  "module.device.check": () => {
    if (query.has("damaged")) throw new BridgeFailure("INTERNAL", "java.lang.UnsatisfiedLinkError: dlopen failed: library \"libnuke_risk.so\" not found");
    const bad = query.has("alert");
    return {
      verdict: bad ? "ALERT" : query.has("caution") ? "CAUTION" : "TRUSTED",
      checks: [
        ...(bad ? [{ id: "frida", level: "ALERT" as const, detail: "Frida seen in the memory map, Frida seen in the thread names" }] : []),
        ...(query.has("caution") ? [{ id: "mounts", level: "WARN" as const, detail: "a system partition is an overlay" }] : []),
        { id: "maps_tools", level: "INFO", detail: "Xposed family, Magisk" }, { id: "bootloader", level: "INFO", detail: "bootloader is unlocked" },
        { id: "signature_path", level: "UNKNOWN", detail: "module library not loaded, libc matches" },
        { id: "debugger", level: "OK", detail: "no tracer attached" }, { id: "selinux", level: "OK", detail: "enforcing" },
      ],
      flags: [
        ...(bad ? [{ name: "FRIDA", kind: "HARD" as const, tripped: true }, { name: "HOOK_SURFACE", kind: "WEAK" as const, tripped: true }] : []),
        { name: "XPOSED", kind: "ENV", tripped: false }, { name: "MAGISK", kind: "ENV", tripped: false }, { name: "BOOT_UNLOCKED", kind: "ENV", tripped: false },
      ],
    };
  },
  "module.features.list": () => ({ features }),
  "module.features.records": () => ({ records: [
    { id: 3, time: Date.now(), title: "Alice", outcome: "DONE", detail: "Sent" },
    { id: 2, time: Date.now() - 3600_000, title: "Bob", outcome: "FAILED", detail: "The network is not available" },
    { id: 1, time: Date.now() - 86400_000, title: "Alice", outcome: "UNKNOWN", detail: "No answer within 30 s" },
  ] }),
  // As FeatureManager does it: switching off works at once, switching on only for hot features.
  "module.features.set": ({ id, enabled }) => change(id, (x) => ({ ...x, enabled, installed: enabled && x.hotToggle, restartRequired: enabled && !x.hotToggle, status: enabled ? "AVAILABLE" : "DISABLED" })),
  "module.features.run": () => ({}),
  "module.options.set": ({ id, key, value }) => setValue(id, key, value),
  "module.options.set_file": ({ id, key }) => setValue(id, key, ""),
  "module.settings.get": () => settings,
  "module.settings.set": (s) => {
    settings = { ...settings, ...s };
    if (s.theme) notify("ui.themeChanged", { theme: s.theme === "dark" ? "dark" : "light" });
    notify("i18n.changed");
    return settings;
  },
  "module.background.get": () => ({ data: picture }),
  "module.background.set": ({ data }) => { settings = { ...settings, hasBackground: data !== null }; return {}; },
  "module.config.export": () => ({ text: JSON.stringify({ version: 1, features }, null, 2) }),
  "module.config.import": () => { throw new BridgeFailure("INVALID_ARGUMENT", "config is not JSON"); },
  "module.diagnostics.get": () => diagnostics,
  "module.diagnostics.report": () => ({ info: "mock" as Json }),
  "module.diagnostics.export": () => ({ place: "Download/Nuke/nuke-diagnostics-20260101-120000.zip" }),
  "module.failures.clear": () => { diagnostics = { ...diagnostics, failures: [] }; return {}; },
  "module.queries.get": () => queries,
  "module.capabilities.list": () => ({ capabilities }),
  "module.queries.rescan": () => {
    const { total } = queries;
    let done = 0;
    const step = () => {
      queries = { ...queries, scan: { ...queries.scan, state: done < total ? "RUNNING" : "FINISHED", done, total } };
      notify("queries.changed");
      if (done++ < total) setTimeout(step, 250);
    };
    step();
    return {};
  },
  "module.data.clear": () => ({}),
  "module.safe_mode.set": ({ on }) => {
    diagnostics = { ...diagnostics, safeModeNextStart: on };
    return { safeModeNextStart: on, restartRequired: on };
  },
  "module.mcp.get": () => mcp,
  "module.mcp.set": ({ destructive, ...s }) => {
    mcp = { ...mcp, ...s, destructive: mcp.destructive.map((d) => (destructive ? { ...d, allowed: destructive.includes(d.id) } : d)) };
    return (mcp = { ...mcp, running: mcp.enabled });
  },
  "module.mcp.tokens.create": (spec) => {
    const id = Math.random().toString(16).slice(2, 14);
    mcp = { ...mcp, tokens: [...mcp.tokens, { ...token, ...spec, id }] };
    return { id, secret: `nuke_${id}_${"0123456789abcdef".repeat(4)}` };
  },
  "module.mcp.tokens.revoke": ({ id }) => { mcp = { ...mcp, tokens: mcp.tokens.filter((k) => k.id !== id) }; return {}; },
  "module.mcp.tokens.revoke_all": () => { mcp = { ...mcp, tokens: [] }; return {}; },
  "module.mcp.reset": () => (mcp = { ...mcp, damaged: false, enabled: false, running: false, tokens: [] }),
  "protocol.proto_encode": () => ({ bytes: "EAcaBHRleHQ=" }),
  "protocol.proto_decode": () => ({ message: { 1: { 1: 0 }, 2: "text", 6: { 100: { $varint: "7412345678901234567" } } } }),
  "protocol.cgi_send": () => ({ errType: 0, errCode: 0, errMsg: null, body: "CgIIABIEdGV4dA==" }),
  "module.templates.get": () => ({ templates: samples ? [{ id: "sample", features: ["chat.rotate_avatars"] }] : [] }),
  "module.templates.apply": () => ({}),
  "module.link.open": () => ({}),
  "app.status.get": () => app,
  "app.icon.set": ({ shown }) => { app = { ...app, iconShown: shown }; return {}; },
  "app.export_apk": () => ({}),
  "app.open_host": () => { throw new BridgeFailure("NOT_FOUND", "The host is not installed"); },
};

const plain = { text: "", items: [], limit: 0, sections: [], note: "", input: null, peers: null };
const cancel = { text: "Cancel", main: false };
const dialogs: Record<string, DialogContent> = {
  ask: { ...plain, title: "Confirm", text: "Save this picture?", buttons: [cancel, { text: "Save", main: true }] },
  input: { ...plain, title: "Rename", text: "Only you see this name.", input: { hint: "Name", text: "Alice", maxLength: 20, lines: 1, mayBeEmpty: true, pin: false }, buttons: [cancel, { text: "Save", main: true }] },
  forward: { ...plain, title: "Forward to", input: { hint: "Leave a message", text: "", maxLength: 200, lines: 3, mayBeEmpty: true, pin: false }, peers: { groups: true, official: false, limit: 9, chosen: [] }, buttons: [cancel, { text: "Send", main: true }] },
  pin: { ...plain, title: "Password", text: "Check it before you save it.", input: { hint: "6 digits", text: "", maxLength: 6, lines: 1, mayBeEmpty: false, pin: true }, buttons: [cancel, { text: "Save", main: true }] },
  items: { ...plain, title: "Result", items: ["Rock", "Scissors", "Paper", "Random"], buttons: [cancel] },
  many: { ...plain, title: "Forward to", text: "Choose at most 2", items: [...peers.map((p) => p.name), ...Array.from({ length: 12 }, (_, i) => `Friend ${i}`)], limit: 2, buttons: [cancel, { text: "Forward", main: true }] },
  details: { ...plain, title: "Message details", note: "Tap a value to copy it", buttons: [cancel, { text: "Save", main: false }, { text: "Copy all", main: true }], sections: [
    { title: "Sender", rows: [["Name", "Alice"], ["ID", "wxid_example1"]] }, { title: "Links", rows: [["Page", `https://example.com/${"abcdef0123456789/".repeat(20)}`], ["Picture", "https://example.com/picture.jpg"]] },
  ] },
};
const panel = ["scan", "pay", "moments", "channels", "mini_programs", "favorites", "search", "settings"];
dialogs.panel = { ...plain, title: "Side panel", items: ["Scan", "Money", "Moments", "Channels", "Mini programs", "Favorites", "Search", "Nuke settings"], buttons: [], panel: { icons: panel } };
dialogs.stickers = { ...plain, title: "表情面板", buttons: [], tray: "STICKERS" }; // i18n-ignore
dialogs.voices = { ...plain, title: "语音面板", buttons: [], tray: "VOICES" }; // i18n-ignore
const dialog = dialogs[query.get("dialog") ?? ""];
const tray = mockTray(dialog?.tray === "VOICES", query.has("empty"), () => notify("ui.trayChanged"));
if (dialog?.tray) {
  document.documentElement.toggleAttribute("data-dialog", true);
  document.documentElement.style.background = "linear-gradient(rgb(0 0 0 / .28), rgb(0 0 0 / .28)), #ededed";
} else if (dialog) {
  document.documentElement.toggleAttribute("data-dialog", true);
  document.documentElement.style.background = `linear-gradient(rgb(0 0 0 / .6), rgb(0 0 0 / .6)), url("${picture}") center / cover`;
}

const bridge = {
  async call(method: string, params: { id: keyof Endpoints; input: never }) {
    await new Promise((done) => setTimeout(done, 60));
    if (query.has("fail")) throw new BridgeFailure("TIMEOUT", "No answer to ui.init");
    if (method === "ui.init") {
      return {
        mode: dialog ? "dialog" : welcomeOnly ? "welcome" : query.has("standalone") ? "standalone" : "host", dialog, language: settings.language, strings: strings[settings.language === "system" ? "zh-Hans" : settings.language],
        theme: query.get("theme") ?? "light", insets: { top: 24, bottom: 16 },
        info: { version: "2.0.0", buildId: "2.0.0+1000-2cab10d", buildType: "mock", loader: "ZYGISK", framework: "Zygisk/LSPlant", frameworkApi: 0, hostVersion: "8.0.81",
          zygiskRecord: "pre_ok\nartifacts_written\nclassloader_ok\nnatives_registered\nbootstrap_returned" },
      };
    }
    if (method === "ui.tray") return tray(params as never);
    if (method === "ui.answer" || method === "ui.close") console.info(method, JSON.stringify(params));
    if (method === "ui.pickPicture") notify("ui.picturePicked", { data: picture });
    if (method === "ui.pickFile") {
      const { id, key } = params as unknown as { id: string; key: string };
      setValue(id, key, `${key}-${Date.now()}/IMG_20260101_120000.jpg`);
      notify("ui.filePicked");
    }
    return method === "cap.call" ? endpoints[params.id](params.input) : null;
  },
  tell: (method: string, params: unknown) => console.info(method, JSON.stringify(params)),
  on(method: string, listener: (params: unknown) => void) {
    listeners.set(method, listener);
    return () => void listeners.delete(method);
  },
} as unknown as Bridge;

mount(bridge);
const click = (text: string) => {
  const [, label, value] = /^(.+?)=(.*)$/.exec(text) ?? [];
  const field = label && document.querySelector<HTMLInputElement | HTMLTextAreaElement>(`input[aria-label="${label}"], textarea[aria-label="${label}"]`);
  if (field) {
    // React only hears of a value that was not set through its own setter.
    Object.getOwnPropertyDescriptor(Object.getPrototypeOf(field) as object, "value")!.set!.call(field, value);
    return void field.dispatchEvent(new Event("input", { bubbles: true }));
  }
  const buttons = [...document.querySelectorAll("button")].reverse();
  (buttons.find((b) => b.textContent.includes(text)) ?? buttons.find((b) => b.getAttribute("aria-label") === text))?.click();
};
query.get("open")?.split("|").forEach((text, i) => setTimeout(click, 600 + i * 700, text));
addEventListener("keydown", (e) => e.key === "Escape" && notify("ui.back"));
