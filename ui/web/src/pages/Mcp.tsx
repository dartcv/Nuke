import { useEffect, useState } from "react";
import type { McpState, Scope, Token, TokenSpec } from "../bridge/protocol";
import { TextDialog } from "../components/TextDialog";
import { useApp } from "../context";
import type { Translate } from "../i18n/i18n";
import { clientConfig, parsePeers } from "../mcp";
import { Badge, CheckRow, Code, Dialog, Group, Mark, NavRow, Page, Pill, Row, Segments, SwitchRow, TextArea, TextField } from "../nukeui";

const SCOPES = { READ: "web_mcp_scope_read", WRITE: "web_mcp_scope_write", DESTRUCTIVE: "web_mcp_scope_destructive", ADMIN: "web_mcp_scope_admin" } as const;
const DAY = 86_400_000;

type Shown = "port" | "create" | "revoke_all" | { secret: string } | { token: Token } | null;

/** The MCP server and its tokens. */
export function Mcp({ back }: { back(): void }) {
  const { state, store, t } = useApp();
  const [asked, setAsked] = useState(false);
  const load = () => void store.loadMcp().then(() => setAsked(true));
  useEffect(load, [store]);
  const m = state.mcp;
  return (
    <Page title={t("web_mcp")} back={back} backLabel={t("web_back")}>
      {m ? <Server m={m} /> : asked && <Group><Row title={t("web_load_failed")} subtitle={t("web_retry")} icon={<Badge icon="refresh" />} onClick={load} /></Group>}
    </Page>
  );
}

function Server({ m }: { m: McpState }) {
  const { store, t } = useApp();
  const [shown, show] = useState<Shown>(null);
  const close = () => show(null);
  const off = m.damaged;
  const allowed = m.destructive.filter((d) => d.allowed).map((d) => d.id);
  return (
    <>
      {m.damaged && (
        <Group><Row title={t("web_mcp_damaged")} icon={<Mark tone="danger" />} more={<Pill tone="danger">{t("web_mcp_reset")}</Pill>} onClick={() => void store.resetMcp()} /></Group>
      )}
      <Group title={t("web_mcp_desc")} lines={64}>
        <SwitchRow
          title={t("web_mcp_enabled")} subtitle={status(m, t)} icon={<Badge icon="plugs" />} more={m.error && <Code>{m.error}</Code>}
          on={m.enabled} disabled={off} onChange={(enabled) => void store.setMcp({ enabled })}
        />
        <NavRow title={t("web_mcp_port")} icon={<Badge icon="code" />} status={m.port} disabled={off} onClick={() => show("port")} />
        <SwitchRow
          title={t("web_mcp_lan")} subtitle={t("web_mcp_lan_desc")} icon={<Badge icon="wifi" />}
          on={m.lan} disabled={off} onChange={(lan) => void store.setMcp({ lan })}
        />
      </Group>
      <Group title={t("web_mcp_tokens")} lines={64}>
        {m.tokens.map((k) => (
          <NavRow
            key={k.id} title={k.name} subtitle={summary(k, t)} icon={<Badge icon="key" tone={k.valid && !k.otherAccount ? "accent" : "danger"} />}
            more={(!k.valid || k.otherAccount) && <Pill tone="danger">{t(k.valid ? "web_mcp_other_account" : "web_mcp_expired")}</Pill>} onClick={() => show({ token: k })}
          />
        ))}
        <NavRow title={t("web_mcp_create")} subtitle={m.tokens.length === 0 && t("web_mcp_no_tokens")} icon={<Badge icon="plus" />} disabled={off} onClick={() => show("create")} />
        {m.tokens.length > 1 && <Row title={t("web_mcp_revoke_all")} icon={<Badge icon="trash" tone="danger" />} onClick={() => show("revoke_all")} />}
      </Group>
      {m.destructive.length > 0 && (
        <Group title={t("web_mcp_destructive")} lines={14}>
          {m.destructive.map(({ id, allowed: on }) => (
            <SwitchRow
              key={id} title={t.find(`cap_${id.replace(/\./g, "_")}_title`) ?? id} on={on} disabled={off}
              onChange={(next) => void store.setMcp({ destructive: next ? [...allowed, id] : allowed.filter((a) => a !== id) })}
            />
          ))}
        </Group>
      )}
      {shown === "port" ? <Port port={m.port} onClose={close} />
        : shown === "create" ? <Create onClose={close} onDone={(secret) => show({ secret })} />
        : shown === "revoke_all" ? <Revoke title={t("web_mcp_revoke_all")} id={null} onClose={close} />
        : shown && "token" in shown ? <Revoke title={shown.token.name} text={summary(shown.token, t)} id={shown.token.id} onClose={close} />
        : shown && (
          <TextDialog title={t("web_mcp_secret")} text={clientConfig(m, shown.secret)} keep onClose={close}>
            <p className="nk-hint">{t("web_mcp_secret_hint")}</p>
            <Code>adb forward tcp:{m.port} tcp:{m.port}</Code>
          </TextDialog>
        )}
    </>
  );
}

function status(m: McpState, t: Translate): string {
  if (m.running && m.lan && m.addresses.length === 0) return t("web_mcp_no_network");
  if (m.running) return t("web_mcp_running", (m.lan ? m.addresses : ["127.0.0.1"]).map((a) => `${a}:${m.port}`).join(" "));
  return t(m.safeMode ? "web_mcp_safe_mode" : m.error ? "web_mcp_failed" : "web_mcp_off");
}

function summary(k: Token, t: Translate): string {
  const parts = k.scopes.map((s) => t(SCOPES[s]));
  if (k.messageEvents) parts.push(t("web_mcp_messages"));
  parts.push(k.peers ? t("web_mcp_peers_some", k.peers.length) : t("web_mcp_peers_all"));
  return parts.join(" · ");
}

/** Null revokes every token. */
function Revoke({ title, text, id, onClose }: { title: string; text?: string; id: string | null; onClose(): void }) {
  const { store, t } = useApp();
  return (
    <Dialog title={title} onClose={onClose} actions={[{ text: t("web_cancel") }, { text: t("web_mcp_revoke"), tone: "danger", run: () => store.revokeToken(id) }]}>
      {text && <p className="nk-say">{text}</p>}
      <p className="nk-say">{t("web_mcp_revoke_confirm")}</p>
    </Dialog>
  );
}

function Port({ port, onClose }: { port: number; onClose(): void }) {
  const { store, t } = useApp();
  const [text, setText] = useState(String(port));
  const value = /^\d{1,5}$/.test(text) ? Number(text) : 0;
  const wrong = value < 1024 || value > 65535;
  return (
    <Dialog
      title={t("web_mcp_port")} onClose={onClose}
      actions={[{ text: t("web_cancel") }, { text: t("web_save"), tone: "accent", disabled: wrong || value === port, run: () => void store.setMcp({ port: value }) }]}
    >
      <TextField label={t("web_mcp_port")} value={text} onChange={setText} inputMode="numeric" maxLength={5} wrong={wrong} />
      <p className={`nk-hint ${wrong ? "wrong" : ""}`}>{t("web_mcp_port_hint")}</p>
    </Dialog>
  );
}

function Create({ onClose, onDone }: { onClose(): void; onDone(secret: string): void }) {
  const { store, t } = useApp();
  const [name, setName] = useState("");
  const [scopes, setScopes] = useState<Scope[]>(["READ"]);
  const [messageEvents, setMessageEvents] = useState(false);
  const [peers, setPeers] = useState("");
  const [days, setDays] = useState("0");
  const parsed = parsePeers(peers);
  const wrong = "wrong" in parsed ? parsed.wrong : null;
  const create = async (allowed: TokenSpec["peers"]) => {
    const expiresAt = days === "0" ? null : Date.now() + Number(days) * DAY;
    const secret = await store.createToken({ name: name.trim(), scopes, peers: allowed, messageEvents: messageEvents && scopes.includes("READ"), expiresAt });
    if (secret) onDone(secret);
    return false;
  };
  return (
    <Dialog
      title={t("web_mcp_create")} onClose={onClose}
      actions={[
        { text: t("web_cancel") },
        { text: t("web_mcp_create"), tone: "accent", disabled: !name.trim() || !scopes.length || wrong !== null, run: () => ("peers" in parsed ? create(parsed.peers) : false) },
      ]}
    >
      <Group title={t("web_mcp_name")}>
        <TextField label={t("web_mcp_name")} value={name} onChange={setName} maxLength={64} placeholder={t("web_mcp_name_hint")} />
      </Group>
      <Group title={t("web_mcp_scopes")}>
        {(Object.keys(SCOPES) as Scope[]).map((s) => (
          <CheckRow key={s} title={t(SCOPES[s])} on={scopes.includes(s)} onChange={(on) => setScopes(on ? [...scopes, s] : scopes.filter((x) => x !== s))} />
        ))}
        {scopes.includes("ADMIN") && <p className="nk-hint under">{t("web_mcp_scope_admin_desc")}</p>}
        {scopes.includes("READ") && <SwitchRow title={t("web_mcp_messages")} subtitle={t("web_mcp_messages_desc")} on={messageEvents} onChange={setMessageEvents} />}
      </Group>
      <Group title={t("web_mcp_peers")}>
        <TextArea label={t("web_mcp_peers")} value={peers} rows={3} wrong={wrong !== null} onChange={setPeers} />
        <p className={`nk-hint under ${wrong !== null ? "wrong" : ""}`}>{wrong !== null ? t("web_mcp_peers_wrong", wrong) : t("web_mcp_peers_desc")}</p>
      </Group>
      <Group title={t("web_mcp_expiry")}>
        <Segments
          label={t("web_mcp_expiry")} value={days} onChange={setDays}
          options={[{ value: "0", text: t("web_mcp_expiry_never") }, { value: "1", text: t("web_mcp_expiry_day") }, { value: "30", text: t("web_mcp_expiry_month") }]}
        />
      </Group>
    </Dialog>
  );
}
