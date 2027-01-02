// The messages of docs/10 section 5 and the module.* endpoints. Keep in step with ManagementEndpoints.kt.

export type Json = null | boolean | number | string | Json[] | { [key: string]: Json };

export interface Insets { top: number; right: number; bottom: number; left: number }
export type Theme = "light" | "dark";

export interface ModuleInfo {
  version: string;
  buildId: string;
  buildType: string;
  loader?: string;
  framework?: string;
  frameworkApi?: number;
  hostVersion?: string;
  zygiskRecord?: string | null;
  safeMode?: boolean;
}

export interface InitResult {
  mode: "host" | "welcome" | "standalone" | "dialog";
  info: ModuleInfo;
  language: Language;
  strings: Record<string, string>;
  theme: Theme;
  insets: Partial<Insets>;
  /** What the page shows as a dialog; there in that mode only. */
  dialog?: DialogContent;
}

/** With items the answer is one of them, or up to `limit` when that is not 0. */
export interface DialogContent {
  title: string;
  text: string;
  items: string[];
  limit: number;
  /** Rows are a label and a value. */
  sections: { title: string; rows: [string, string][] }[];
  note: string;
  /** A `pin` is exactly `maxLength` digits and is hidden at first. */
  input: { hint: string; text: string; maxLength: number; lines: number; mayBeEmpty: boolean; pin: boolean } | null;
  /** Conversations to choose from, at least one and at most `limit`. */
  peers: { groups: boolean; official: boolean; limit: number; chosen: string[] } | null;
  buttons: { text: string; main: boolean }[];
  /** A bar from 0 to 1 while work is under way; null hides it. */
  progress?: number | null;
  /** The items are a panel at the left edge, each with one of the pictures that Panel.tsx knows; `peers` of the answer opens a chat. */
  panel?: { icons: string[] } | null;
  /** The page shows these files at the lower edge, which it reads and changes by ui.tray, and nothing else of this. */
  tray?: TrayKind | null;
}

export type TrayKind = "STICKERS" | "VOICES";
export interface TrayFile { id: string; name: string }
/** The one with the id "" is always there and has no name of its own; the others are named by their ids. */
export interface TrayPack { id: string; files: TrayFile[] }
/** `shown` is the pack that the user looked at last. The switches are options of the feature, by their keys. */
export interface TrayState { packs: TrayPack[]; shown: string; switches: Record<string, boolean> }

/** What ui.tray does (TrayCalls.kt), to [params, result]. */
export interface TrayActions {
  read: [Empty, TrayState];
  /** Data URLs by file; those without a picture are missing. */
  pictures: [{ files: string[] }, Record<string, string>];
  /** In ms. */
  lengths: [{ files: string[] }, Record<string, number>];
  send: [{ file: string }, null];
  /** Here only, in the place of what played before. Gives its length in ms. */
  play: [{ file: string }, number];
  stop: [Empty, null];
  show: [{ pack: string }, null];
  switch: [{ key: string; on: boolean }, null];
  /** Opens Android's page for files; ui.trayChanged follows when they are there. */
  add: [{ pack: string }, null];
  move: [{ files: string[]; pack: string }, TrayState];
  remove: [{ files: string[] }, TrayState];
  rename: [{ file: string; name: string }, TrayState];
  add_pack: [{ name: string }, TrayState];
  rename_pack: [{ pack: string; name: string }, TrayState];
  remove_pack: [{ pack: string }, TrayState];
}

/** The place of a button, or null for a tap on the one item in `chosen`. The rest is there when the dialog asks for it, else empty. */
export interface DialogAnswer { button: number | null; chosen: number[]; typed: string; peers: string[] }

export type Language = "system" | "zh-Hans" | "zh-Hant" | "en";
export type FeatureStatus =
  | "AVAILABLE" | "PENDING" | "DISABLED" | "LOCKED_QUERY" | "LOCKED_DEPENDENCY" | "LOCKED_FAILURE" | "SAFE_MODE" | "NOT_IN_PROCESS";

export const isLocked = (status: FeatureStatus) => status.startsWith("LOCKED_");

interface OptionBase<K extends string, V> { key: string; kind: K; default: V; value: V }
export type FeatureOption =
  | OptionBase<"bool", boolean>
  | (OptionBase<"int", number> & { min: number; max: number })
  | (OptionBase<"string", string> & { maxLength: number })
  /** The value is "" for none, or stands for a secret that the page does not get. */
  | (OptionBase<"secret", string> & { maxLength: number })
  | (OptionBase<"enum", string> & { values: string[] })
  | (OptionBase<"enum_set", string[]> & { values: string[] })
  | (OptionBase<"string_list", string[]> & { maxItems: number })
  /** Ids of conversations; `groups` and `official` allow more than friends. */
  | (OptionBase<"peer_list", string[]> & { groups: boolean; official: boolean; maxItems: number })
  /** Entries are "id=number"; the id "*" stands for every other conversation. */
  | (OptionBase<"peer_numbers", string[]> & { groups: boolean; official: boolean; maxItems: number; min: number; max: number })
  | (OptionBase<"peer_groups", PeerGroup[]> & { groups: boolean; maxItems: number; maxPeers: number })
  | (OptionBase<"peer_pictures", PeerPicture[]> & { groups: boolean; official: boolean; maxItems: number })
  /** Minutes since midnight. */
  | OptionBase<"time", number>
  /** #AARRGGBB, or "" for none. */
  | OptionBase<"color", string>
  /** The user's name for a file behind the folder it is in, or "" for none. `accept` is a MIME type; pictures get at most `side` pixels, unless that is 0. */
  | (OptionBase<"file", string> & { accept: string; maxBytes: number; side: number })
  /** A button. */
  | OptionBase<"action", null>;

/** Friends under a name, by the ids of the conversations. The picture is a data URL or empty. */
export type PeerGroup = { name: string; peers: string[]; picture: string };

/** A picture for a conversation, as a data URL. */
export type PeerPicture = { peer: string; picture: string };

export interface Feature {
  id: string;
  category: string;
  hotToggle: boolean;
  status: FeatureStatus;
  enabled: boolean;
  installed: boolean;
  restartRequired: boolean;
  /** Whether there is something in its history. */
  hasRecords: boolean;
  options: FeatureOption[];
  reasons: LockReason[];
}

/** Something that a feature did on its own; newest first. */
export interface HistoryEntry { id: number; time: number; title: string; outcome: "DONE" | "FAILED" | "UNKNOWN"; detail: string }

/** One step from what is locked to the root of the problem. */
export interface LockReason { kind: string; subjectId: string; detail: string | null }

export interface Queries {
  identity: string | null;
  total: number;
  ok: number;
  pending: number;
  restartRequired: boolean;
  failed: { id: string; status: string; reasons: LockReason[] }[];
  scan: { state: "IDLE" | "RUNNING" | "FINISHED" | "FAILED"; done: number; total: number; error: string | null };
}

/** Something that features can do in WeChat, or an event they can hear. */
export interface Capability {
  id: string;
  kind: "CAPABILITY" | "EVENT";
  risk: "READ" | "WRITE" | "DESTRUCTIVE";
  available: boolean;
  /** Only a scan is missing. */
  pending: boolean;
  reasons: LockReason[];
}

export interface FailureRecord {
  ownerType: string;
  ownerId: string;
  phase: string;
  errorClass: string;
  message: string | null;
  stackTrace: string;
  timestamp: number;
  hostVersion: string;
  process: string;
}

export interface Diagnostics { failures: FailureRecord[]; safeMode: boolean; safeModeNextStart: boolean }
/** Of the page itself (UiSettings.kt). */
export interface Settings {
  language: Language;
  developerMode: boolean;
  /** A click vibrates. */
  haptics: boolean;
  theme: "system" | Theme;
  /** #RRGGBB; null is the default. */
  accent: string | null;
  recentAccents: string[];
  /** Pixels. */
  backgroundBlur: number;
  /** This and the next in percent. */
  backgroundDim: number;
  cardOpacity: number;
  cardBlur: boolean;
  /** The questions for new users were answered. */
  welcomed: boolean;
  /** Whether there is a picture behind the page; it has endpoints of its own. */
  readonly hasBackground: boolean;
}

/** Who is logged in, or nulls. The avatar is a data URL. */
export interface Conversation { peer: { type: string; id: string }; name: string; unread: number; isMuted: boolean }

export interface Account { uid: string | null; nick: string | null; avatar: string | null }

/**
 * Whether a framework loads the module, as the module's own app sees it (Activation.kt). STALE: WeChat still runs another build;
 * UNSUPPORTED: it does not run as 64-bit ARM. Zygisk cannot be seen, so NONE does not mean that nothing loads it.
 */
export interface AppStatus {
  state: "ACTIVE" | "STALE" | "UNSUPPORTED" | "OUT_OF_SCOPE" | "NONE";
  framework: string | null;
  api: number | null;
  iconShown: boolean;
}

/** A request to WeChat's servers (CgiSend.kt). The last two are its numbers on the long connection, 0 without one. */
export interface CgiRequest { uri: string; cgi: number; body: string; cmdId: number; respCmdId: number }
/** Both numbers are 0 after a success. */
export interface CgiAnswer { errType: number; errCode: number; errMsg: string | null; body: string }

export interface Template { id: string; features: string[] }

export type PeerKind = "friend" | "group" | "official";

/** Somebody to choose, by the id of the conversation. */
export interface PeerEntry { id: string; name: string; kind: PeerKind }

/** What an id says about its conversation, for those that WeChat does not list. Groups shared with WeCom have ids of their own. */
export const isGroup = (id: string) => /@(im\.)?chatroom$/.test(id);
export const kindOf = (id: string): PeerKind => (isGroup(id) ? "group" : /^gh_[^@]*$/.test(id) ? "official" : "friend");

export type DeviceLevel = "ALERT" | "WARN" | "INFO" | "UNKNOWN" | "OK";
export type FlagKind = "HARD" | "WEAK" | "ENV" | "NOTE";
/** What the check of the device and the process found (DeviceCheck.kt), the worst first. Details are in English. */
export interface DeviceReport {
  verdict: "TRUSTED" | "CAUTION" | "ALERT" | "UNKNOWN";
  checks: { id: string; level: DeviceLevel; detail: string }[];
  flags: { name: string; kind: FlagKind; tripped: boolean }[];
}

export type Scope = "READ" | "WRITE" | "DESTRUCTIVE" | "ADMIN";
export interface Peer { type: "FRIEND" | "GROUP"; id: string }
export interface TokenSpec {
  name: string;
  scopes: Scope[];
  /** Null means every conversation. */
  peers: Peer[] | null;
  messageEvents: boolean;
  /** Milliseconds since the epoch; null means never. */
  expiresAt: number | null;
}
export interface Token extends TokenSpec { id: string; allow: string[]; deny: string[]; callsPerMinute: number; createdAt: number; valid: boolean; otherAccount: boolean }
export interface McpSettings { enabled: boolean; port: number; lan: boolean }
export interface McpState extends McpSettings {
  running: boolean;
  error: string | null;
  /** Where other devices find this one. */
  addresses: string[];
  safeMode: boolean;
  damaged: boolean;
  destructive: { id: string; allowed: boolean }[];
  tokens: Token[];
}
type Empty = Record<string, never>;

/** Endpoint id to [input, output]. */
export interface Endpoints {
  "module.info.get": [Empty, ModuleInfo];
  "module.account.get": [Empty, Account];
  "module.peers.list": [Empty, { peers: PeerEntry[] }];
  /** Data URLs by id, at most 16 at once; those without a picture are missing. Only for what `module.peers.list` gave. */
  "module.peers.pictures": [{ ids: string[] }, { pictures: Record<string, string> }];
  /** In the order of WeChat's main screen. */
  "conversation.list": [{ limit: number }, { conversations: Conversation[]; total: number }];
  "module.device.check": [Empty, DeviceReport];
  /** Sets of features for new users. Applying one only switches on. */
  "module.templates.get": [Empty, { templates: Template[] }];
  "module.templates.apply": [{ id: string }, Empty];
  "module.link.open": [{ link: "source" | "channel" }, Empty];
  "module.features.list": [Empty, { features: Feature[] }];
  "module.features.records": [{ id: string }, { records: HistoryEntry[] }];
  "module.features.set": [{ id: string; enabled: boolean }, Feature];
  /** Does what the button `key` of a feature stands for; UNAVAILABLE while the feature does not run. */
  "module.features.run": [{ id: string; key: string }, Empty];
  "module.options.set": [{ id: string; key: string; value: Json }, Feature];
  /** Takes the file of an option away. ui.pickFile chooses one. */
  "module.options.set_file": [{ id: string; key: string; file: null }, Feature];
  "module.settings.get": [Empty, Settings];
  "module.settings.set": [Partial<Settings>, Settings];
  /** A data URL. */
  "module.background.get": [Empty, { data: string | null }];
  "module.background.set": [{ data: string | null }, Empty];
  "module.config.export": [Empty, { text: string }];
  "module.config.import": [{ text: string }, Empty];
  "module.diagnostics.get": [Empty, Diagnostics];
  "module.diagnostics.report": [Empty, Record<string, Json>];
  "module.diagnostics.export": [Empty, { place: string }];
  "module.failures.clear": [{ ownerType?: string; ownerId?: string }, Empty];
  "module.queries.get": [Empty, Queries];
  "module.capabilities.list": [Empty, { capabilities: Capability[] }];
  "module.queries.rescan": [Empty, Empty];
  "module.data.clear": [Empty, Empty];
  "module.safe_mode.set": [{ on: boolean }, { safeModeNextStart: boolean; restartRequired: boolean }];
  "module.mcp.get": [Empty, McpState];
  "module.mcp.set": [Partial<McpSettings> & { destructive?: string[] }, McpState];
  "module.mcp.tokens.create": [TokenSpec, { id: string; secret: string }];
  "module.mcp.tokens.revoke": [{ id: string }, Empty];
  "module.mcp.tokens.revoke_all": [Empty, Empty];
  "module.mcp.reset": [Empty, McpState];
  /** From here on capabilities; there are more, but the page needs no others yet. Bytes are Base64. */
  "protocol.cgi_send": [CgiRequest, CgiAnswer];
  "protocol.proto_encode": [{ message: unknown }, { bytes: string }];
  "protocol.proto_decode": [{ bytes: string }, { message: unknown }];
  /** The module's own app only. */
  "app.status.get": [Empty, AppStatus];
  "app.icon.set": [{ shown: boolean }, Empty];
  "app.open_host": [Empty, Empty];
  "app.export_apk": [Empty, Empty];
}

/** Method to [params, result]. */
export interface Methods {
  "ui.init": [Empty, InitResult];
  "ui.close": [Empty, null];
  "ui.toast": [{ key: string }, null];
  /** ui.picturePicked has the answer: `data` is a data URL, and nothing is there when the user chose nothing. */
  "ui.pickPicture": [{ side: number }, null];
  /** For the option `key` of the feature `id`. When the user is done, ui.filePicked comes, with an `error` if there is no file because of one. */
  "ui.pickFile": [{ id: string; key: string; type: string; maxBytes: number; side: number }, null];
  /** Starts WeChat again, so the page is gone after it. */
  "ui.restart": [Empty, null];
  "ui.answer": [DialogAnswer, null];
  /** The action is one of TrayActions, whose parameters stand beside it. */
  "ui.tray": [{ action: keyof TrayActions; [key: string]: Json }, unknown];
  "cap.list": [Empty, { id: string; effect: "READ" | "WRITE" }[]];
  "cap.call": [{ id: string; input: unknown }, unknown];
}

export type Notification = "ui.back" | "ui.picturePicked" | "ui.filePicked" | "ui.themeChanged" | "ui.insetsChanged" | "ui.dialogText" | "ui.dialogProgress" | "ui.trayChanged" | "i18n.changed" | "config.changed" | "queries.changed" | "status.changed";
