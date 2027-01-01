import { type ReactNode, useMemo, useState } from "react";
import type { CgiAnswer } from "../bridge/protocol";
import { MAX_BODY, parseBase64, parseHex, parseMessage, toBase64, toHex } from "../bytes";
import { copy } from "../components/copy";
import { useApp } from "../context";
import type { StringKey } from "../i18n/keys.gen";
import { Button, Code, Dialog, Group, Mark, Page, Row, Segments, TextArea, TextField } from "../nukeui";
import { describe } from "../state";

type Format = "json" | "hex" | "base64";
const FORMATS: { value: Format; text: string }[] = [{ value: "json", text: "JSON" }, { value: "hex", text: "Hex" }, { value: "base64", text: "Base64" }];
const WRONG: Record<Format, StringKey> = { json: "web_requests_wrong_json", hex: "web_requests_wrong_hex", base64: "web_requests_wrong_base64" };
const MAX_INT = 0x7fffffff;
/** How much of a long text is shown; copying takes all of it. */
const SHOWN = 4096;

/** The path of a request, or null. */
const pathOf = (text: string) => /^\/[!-~]{1,255}$/.exec(text.trim())?.[0] ?? null;

/** A whole number from `min`, or null. */
const numberOf = (text: string, min: number) => {
  const n = /^\d{1,10}$/.test(text.trim()) ? Number(text) : NaN;
  return n >= min && n <= MAX_INT ? n : null;
};

interface Ready { uri: string; cgi: number; cmdId: number; respCmdId: number; bytes: Uint8Array }

/** For developers: any request to WeChat's servers, and what they answer. */
export function Requests({ back }: { back(): void }) {
  const { state, store, t } = useApp();
  const [path, setPath] = useState("");
  const [number, setNumber] = useState("");
  const [cmd, setCmd] = useState("0");
  const [respCmd, setRespCmd] = useState("0");
  const [format, setFormat] = useState<Format>("json");
  const [text, setText] = useState("");
  const [problem, setProblem] = useState<string | null>(null);
  const [ready, setReady] = useState<Ready | null>(null);
  const [answer, setAnswer] = useState<CgiAnswer | string | null>(null);

  // An empty body is a valid message.
  const body = useMemo(() => (format === "json" ? parseMessage(text.trim() || "{}") : format === "hex" ? parseHex(text) : parseBase64(text)), [format, text]);
  const uri = pathOf(path);
  const cgi = numberOf(number, 1);
  const cmdId = numberOf(cmd, 0);
  const respCmdId = numberOf(respCmd, 0);
  const complete = uri !== null && cgi !== null && cmdId !== null && respCmdId !== null && body !== null;
  const edit = (set: (text: string) => void) => (value: string) => { setProblem(null); set(value); };

  const prepare = async () => {
    if (!complete) return;
    try {
      const bytes = body instanceof Uint8Array ? body : parseBase64(await store.encode(body))!;
      if (bytes.length > MAX_BODY) setProblem(t("web_requests_too_large"));
      else setReady({ uri, cgi, cmdId, respCmdId, bytes });
    } catch (e) {
      setProblem(describe(e));
    }
  };
  const send = ({ bytes, ...request }: Ready) => {
    setAnswer(null);
    void store.sendRequest({ ...request, body: toBase64(bytes) }).then((a) => a !== null && setAnswer(a));
  };
  const note = body === null ? t(WRONG[format]) : problem ?? (body instanceof Uint8Array ? t("web_requests_size", body.length) : t("web_requests_json_hint"));
  return (
    <Page title={t("web_requests")} back={back} backLabel={t("web_back")}>
      <Group>
        <div className="form">
          <p className="nk-hint">{t("web_requests_hint")}</p>
          <Field title={t("web_requests_uri")}><TextField label={t("web_requests_uri")} placeholder="/cgi-bin/micromsg-bin/…" value={path} onChange={edit(setPath)} maxLength={256} wrong={path !== "" && uri === null} /></Field>
          <Field title={t("web_requests_cgi")}><TextField label={t("web_requests_cgi")} value={number} onChange={edit(setNumber)} inputMode="numeric" maxLength={10} wrong={number !== "" && cgi === null} /></Field>
          <Field title={t("web_requests_cmd")} hint={t("web_requests_cmd_hint")}><TextField label={t("web_requests_cmd")} value={cmd} onChange={edit(setCmd)} inputMode="numeric" maxLength={10} wrong={cmdId === null} /></Field>
          <Field title={t("web_requests_resp_cmd")} hint={t("web_requests_resp_cmd_hint")}><TextField label={t("web_requests_resp_cmd")} value={respCmd} onChange={edit(setRespCmd)} inputMode="numeric" maxLength={10} wrong={respCmdId === null} /></Field>
          <Field title={t("web_requests_body")} hint={note} wrong={body === null || problem !== null}>
            <Segments label={t("web_requests_body")} value={format} options={FORMATS} onChange={(f) => { setProblem(null); setFormat(f); }} />
            <TextArea label={t("web_requests_body")} value={text} rows={7} wrong={body === null || problem !== null} onChange={edit(setText)} />
            <p className="nk-hint">{t("web_requests_body_hint")}</p>
          </Field>
          <Button tone="accent" disabled={!complete || state.sending} onClick={() => void prepare()}>{t(state.sending ? "web_requests_sending" : "web_requests_send")}</Button>
        </div>
      </Group>
      {typeof answer === "string" && <Group title={t("web_requests_answer")}><Row title={t("web_requests_failed")} icon={<Mark tone="danger" />} more={<Code>{answer}</Code>} /></Group>}
      {answer !== null && typeof answer === "object" && <Answer key={answer.body} answer={answer} />}
      {ready && (
        <Dialog
          title={t("web_requests_confirm_title", ready.cgi)} onClose={() => setReady(null)}
          actions={[{ text: t("web_cancel") }, { text: t("web_requests_send"), tone: "accent", run: () => send(ready) }]}
        >
          <p className="nk-say">{t("web_requests_confirm", ready.bytes.length, ready.uri)}</p>
          <pre className="nk-code">{toHex(ready.bytes.subarray(0, 256))}{ready.bytes.length > 256 && "…"}</pre>
        </Dialog>
      )}
    </Page>
  );
}

const Field = ({ title, hint, wrong, children }: { title: string; hint?: string; wrong?: boolean; children: ReactNode }) => (
  <div className="nk-part"><h3>{title}</h3>{children}{hint && <p className={`nk-hint ${wrong ? "wrong" : ""}`}>{hint}</p>}</div>
);

function Answer({ answer }: { answer: CgiAnswer }) {
  const { store, t } = useApp();
  const [format, setFormat] = useState<Format>("hex");
  const [json, setJson] = useState<string | null>(null);
  const bytes = useMemo(() => parseBase64(answer.body)!, [answer.body]);
  const done = answer.errType === 0 && answer.errCode === 0;
  const show = async (f: Format) => {
    if (f === "json" && json === null) {
      const message = await store.decode(answer.body);
      if (message === null) return store.notify("web_requests_no_message");
      setJson(JSON.stringify(message, null, 2));
    }
    setFormat(f);
  };
  const text = format === "json" ? json! : format === "hex" ? toHex(bytes) : answer.body;
  return (
    <Group title={t("web_requests_answer")} lines={64}>
      <Row
        title={done ? t("web_requests_done") : t("web_requests_error", answer.errType, answer.errCode)} subtitle={t("web_requests_size", bytes.length)}
        icon={<Mark tone={done ? "success" : "warning"} />} more={answer.errMsg && <Code>{answer.errMsg}</Code>}
      />
      <div className="form">
        <Segments label={t("web_requests_answer")} value={format} options={FORMATS} onChange={(f) => void show(f)} />
        <pre className="nk-code">{text.slice(0, SHOWN)}{text.length > SHOWN && "…"}</pre>
        <Button onClick={() => store.notify(copy(text) ? "web_copied" : "web_copy_failed")}>{t("web_copy")}</Button>
      </div>
    </Group>
  );
}
