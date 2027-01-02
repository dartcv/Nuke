import { expect, test } from "vitest";
import type { PeerEntry } from "../bridge/protocol";
import { entriesOf, firstKind, kindsOf, numbersOf, peerRows } from "./PeerEditor";

const peers: PeerEntry[] = [
  { id: "wxid_alice", name: "Alice", kind: "friend" }, { id: "bob-1990", name: "Bob", kind: "friend" }, { id: "7@chatroom", name: "Family", kind: "group" },
  { id: "gh_0123456789ab", name: "Evening News", kind: "official" },
];
const names = (rows: { name: string }[]) => rows.map((r) => r.name);

test("each list has its own, the chosen first, also those that are gone", () => {
  const chosen = ["bob-1990", "9@im.chatroom", "wxid_gone", "gh_gone"];
  expect(names(peerRows(peers, chosen, "friend", ""))).toEqual(["Bob", "wxid_gone", "Alice"]);
  expect(peerRows(peers, chosen, "group", "")).toEqual([
    { id: "9@im.chatroom", name: "9@im.chatroom", kind: "group", known: false }, { id: "7@chatroom", name: "Family", kind: "group", known: true },
  ]);
  expect(names(peerRows(peers, chosen, "official", ""))).toEqual(["gh_gone", "Evening News"]);
});

test("the search stays in the list and ignores case", () => {
  expect(names(peerRows(peers, [], "group", " FAM"))).toEqual(["Family"]);
  expect(peerRows(peers, [], "friend", "fam")).toEqual([]);
});

test("the lists are what can be chosen, and the first with a choice is open", () => {
  expect(kindsOf({ groups: false })).toEqual(["friend"]);
  expect(kindsOf({ groups: true, official: false })).toEqual(["friend", "group"]);
  const all = kindsOf({ groups: true, official: true });
  expect(all).toEqual(["friend", "group", "official"]);
  expect(firstKind(all, [])).toBe("friend");
  expect(firstKind(all, ["gh_0123456789ab", "7@chatroom"])).toBe("group");
});

test("numbers become entries and back", () => {
  expect(numbersOf(["*=7", "wxid_alice=120"])).toEqual({ "*": "7", wxid_alice: "120" });
  expect(entriesOf({ "*": " 7 ", wxid_alice: "", "7@chatroom": "007" }, 0, 99)).toEqual(expect.arrayContaining(["*=7", "7@chatroom=7"]));
  expect(entriesOf({ "*": "100" }, 0, 99)).toBeNull();
  expect(entriesOf({ "*": "-1" }, 0, 99)).toBeNull();
  expect(entriesOf({ "*": "x" }, 0, 99)).toBeNull();
});
