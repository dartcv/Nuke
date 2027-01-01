import { isGroup, type McpState, type Peer } from "./bridge/protocol";

/** One conversation per line: its id, as WeChat has it (wxid_… for most friends, …@chatroom for a group). No line means all of them. */
export function parsePeers(text: string): { peers: Peer[] | null } | { wrong: string } {
  const ids = [...new Set(text.split("\n").map((l) => l.trim()).filter(Boolean))];
  const wrong = ids.find((id) => !/^[\w.@-]{1,128}$/.test(id));
  if (wrong !== undefined) return { wrong };
  return { peers: ids.length ? ids.map((id) => ({ type: isGroup(id) ? "GROUP" : "FRIEND", id })) : null };
}

/** What an MCP client needs to connect (docs/09 section 9). */
export function clientConfig({ addresses, lan, port }: Pick<McpState, "addresses" | "lan" | "port">, secret: string): string {
  const host = (lan && addresses[0]) || "127.0.0.1";
  const server = { type: "http", url: `http://${host}:${port}/mcp`, headers: { Authorization: `Bearer ${secret}` } };
  return JSON.stringify({ mcpServers: { nuke: server } }, null, 2);
}
