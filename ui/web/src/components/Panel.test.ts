import { expect, test } from "vitest";
import { closes, ICONS, unreadOf } from "./Panel";

const chat = (id: string, unread: number, isMuted = false) => ({ peer: { type: "FRIEND", id }, name: id, unread, isMuted });

test("shows what the user was told of", () => {
  expect(unreadOf([chat("a", 2), chat("b", 0), chat("c", 5, true), chat("d", 1)]).map((c) => c.peer.id)).toEqual(["a", "d"]);
});

test("closes when it was taken far or fast to the left", () => {
  expect(closes(-120, 330, 900)).toBe(true);
  expect(closes(-60, 330, 90)).toBe(true);
  expect(closes(-60, 330, 900)).toBe(false);
  expect(closes(-15, 330, 10)).toBe(false);
  expect(closes(200, 330, 50)).toBe(false);
});

test("has a picture for each entry that the module can name", async () => {
  // The values of the option are the names of the entries.
  const keys = (await import("../i18n/keys.gen?raw")).default as string;
  const names = [...keys.matchAll(/"option_home_side_panel_entries_(\w+)"/g)].map((m) => m[1]!).filter((n) => n !== "title" && n !== "desc");
  expect(names.length).toBeGreaterThan(10);
  expect(Object.keys(ICONS).sort()).toEqual(names.sort());
});
