import { expect, test } from "vitest";
import { duration, isFree, landing, share } from "./Tray";

test("writes lengths as WeChat does", () => {
  expect([400, 12_400, 59_600, 65_000, 125_000].map(duration)).toEqual(["1\u2033", "12\u2033", "1\u203200\u2033", "1\u203205\u2033", "2\u203205\u2033"]);
});

test("draws a line as long as the voice", () => {
  expect(share(30_000)).toBe(0.5);
  expect(share(300)).toBe(0.06);
  expect(share(300_000)).toBe(1);
});

test("lands where the finger threw it", () => {
  expect(landing(-80, 900, false)).toBe("tall");
  expect(landing(200, 900, false)).toBe("close");
  expect(landing(200, 900, true)).toBe("low");
  expect(landing(90, 900, true)).toBe("low");
  expect(landing(90, 900, false)).toBe("low");
  expect(landing(40, 50, false)).toBe("close");
  expect(landing(40, 900, false)).toBe("low");
  expect(landing(-20, 900, true)).toBe("tall");
});

test("knows the names that other packs have", () => {
  const packs = [{ id: "", files: [] }, { id: "Cats", files: [] }];
  expect(isFree(" Cats ", packs)).toBe(false);
  expect(isFree("Cats", packs, "Cats")).toBe(true);
  expect(isFree("Dogs", packs)).toBe(true);
});
