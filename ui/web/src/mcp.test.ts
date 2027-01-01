import { expect, test } from "vitest";
import { clientConfig, parsePeers } from "./mcp";

test("conversations are read line by line", () => {
  expect(parsePeers("")).toEqual({ peers: null });
  expect(parsePeers(" \n ")).toEqual({ peers: null });
  expect(parsePeers("12345678@chatroom\n\n wxid_example1 \n12345678@chatroom\nold-name")).toEqual({
    peers: [{ type: "GROUP", id: "12345678@chatroom" }, { type: "FRIEND", id: "wxid_example1" }, { type: "FRIEND", id: "old-name" }],
  });
  for (const wrong of ["Alice Smith", "wxid_a,wxid_b", "a".repeat(129)]) expect(parsePeers(`wxid_a\n${wrong}`)).toEqual({ wrong });
});

test("the configuration can be pasted", () => {
  const server = (addresses: string[]) => JSON.parse(clientConfig({ lan: addresses.length > 0, addresses, port: 9000 }, "nuke_a_b")).mcpServers.nuke;
  expect(server([])).toEqual({ type: "http", url: "http://127.0.0.1:9000/mcp", headers: { Authorization: "Bearer nuke_a_b" } });
  expect(server(["192.168.1.5", "10.0.0.2"]).url).toBe("http://192.168.1.5:9000/mcp");
});
