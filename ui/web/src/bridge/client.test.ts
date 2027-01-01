import { afterEach, beforeEach, expect, test, vi } from "vitest";
import { type BridgeFailure, createBridge, endpoint } from "./client";

let sent: { id: number; method: string; params: unknown }[];
let bridge: ReturnType<typeof createBridge>;

beforeEach(() => {
  vi.useFakeTimers();
  sent = [];
  bridge = createBridge((json) => sent.push(JSON.parse(json)), 1000);
});
afterEach(() => vi.useRealTimers());

const failure = (p: Promise<unknown>) => p.then(() => { throw new Error("resolved"); }, (e: BridgeFailure) => e);

test("answers are matched by id", async () => {
  const a = bridge.call("cap.list", {});
  const b = bridge.call("cap.call", { id: "x", input: {} });
  expect(sent[0]).toMatchObject({ jsonrpc: "2.0", method: "cap.list", params: {} });
  bridge.receive({ jsonrpc: "2.0", id: sent[1]!.id, result: { b: 1 } });
  bridge.receive({ jsonrpc: "2.0", id: sent[0]!.id, result: [] });
  expect(await a).toEqual([]);
  expect(await b).toEqual({ b: 1 });
});

test("errors carry their code", async () => {
  const a = failure(bridge.call("cap.list", {}));
  bridge.receive({ jsonrpc: "2.0", id: sent[0]!.id, error: { code: -32000, message: "gone", data: { code: "NOT_FOUND" } } });
  expect(await a).toMatchObject({ code: "NOT_FOUND", message: "gone" });
  const b = failure(bridge.call("cap.list", {}));
  bridge.receive({ jsonrpc: "2.0", id: sent[1]!.id, error: { code: -32601, message: "no" } });
  expect(await b).toMatchObject({ code: "PROTOCOL" });
});

test("what asks WeChat's servers may take longer", async () => {
  let done = false;
  const slow = failure(endpoint(bridge, "protocol.cgi_send", { uri: "/cgi-bin/x", cgi: 1, body: "", cmdId: 0, respCmdId: 0 })).then((e) => { done = true; return e; });
  await vi.advanceTimersByTimeAsync(34_000);
  expect(done).toBe(false);
  await vi.advanceTimersByTimeAsync(2000);
  expect(await slow).toMatchObject({ code: "TIMEOUT" });
});

test("a missing answer times out and a late one is ignored", async () => {
  const a = failure(bridge.call("cap.list", {}));
  vi.advanceTimersByTime(1001);
  expect(await a).toMatchObject({ code: "TIMEOUT" });
  bridge.receive({ jsonrpc: "2.0", id: sent[0]!.id, result: [] });
});

test("a bridge that throws rejects the call", async () => {
  const broken = createBridge(() => { throw new Error("no bridge"); });
  expect(await failure(broken.call("cap.list", {}))).toMatchObject({ code: "PROTOCOL", message: "no bridge" });
});

test("notifications reach their listeners until removed", () => {
  const seen: unknown[] = [];
  const off = bridge.on("ui.themeChanged", (p) => seen.push(p));
  bridge.receive({ jsonrpc: "2.0", method: "ui.themeChanged", params: { theme: "dark" } });
  bridge.receive({ jsonrpc: "2.0", method: "ui.back", params: {} });
  off();
  bridge.receive({ jsonrpc: "2.0", method: "ui.themeChanged", params: {} });
  expect(seen).toEqual([{ theme: "dark" }]);
});

test("a message without an answer has no id and cannot fail", () => {
  bridge.tell("ui.haptic", { toggle: false });
  expect(sent).toEqual([{ jsonrpc: "2.0", method: "ui.haptic", params: { toggle: false } }]);
  createBridge(() => { throw new Error("no bridge"); }).tell("ui.haptic", { toggle: true });
});

test("malformed messages are ignored", () => {
  for (const m of [null, 1, "x", [], {}, { id: 99, result: 1 }]) bridge.receive(m);
});
