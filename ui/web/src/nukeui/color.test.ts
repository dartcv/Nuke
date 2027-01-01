import { expect, test } from "vitest";
import { accentVars, contrast, DEFAULT_ACCENT, fromHsv, normalizeHex, PRESETS, toHsv, withRecent } from "./color";

const rgb = (channels: string) => channels.split(" ").map(Number) as [number, number, number];

test("what counts as a colour", () => {
  for (const text of ["#ec4899", " EC4899 ", "ec4899"]) expect(normalizeHex(text)).toBe("#EC4899");
  expect(normalizeHex("#0af")).toBe("#00AAFF");
  for (const text of ["", "#", "#12345", "1234567", "#gggggg", "##EC4899"]) expect(normalizeHex(text)).toBeNull();
});

test("hue, saturation and value, both ways", () => {
  for (const hex of [...PRESETS, "#000000", "#FFFFFF", "#808080", "#FF0000", "#00FF01", "#0100FF"]) expect(fromHsv(toHsv(hex))).toBe(hex);
  expect(toHsv("#00FF00")).toEqual({ h: 120, s: 1, v: 1 });
  expect(toHsv("#FF0001").h).toBeGreaterThan(359);
  expect(fromHsv({ h: 360, s: 1, v: 1 })).toBe("#FF0000");
});

test("the default keeps the steps of the style sheet", () => {
  expect(accentVars(null, "light")).toEqual({});
  expect(accentVars(DEFAULT_ACCENT, "dark")).toEqual({});
});

test("another accent gets its own steps for text", () => {
  expect(accentVars("#3B82F6", "light")["--accent"]).toBe("59 130 246");
  // 35 % black.
  expect(accentVars("#6366F1", "light")["--accent-text"]).toBe("64 66 157");
  // 30 % white.
  expect(accentVars("#6366F1", "dark")["--accent-text"]).toBe("146 148 245");
});

test("every accent can be seen and read, also white and black", () => {
  for (const theme of ["light", "dark"] as const) {
    const surface = theme === "light" ? ([255, 255, 255] as const) : ([22, 22, 22] as const);
    for (const hex of [...PRESETS.slice(1), "#FFFFFF", "#000000", "#FFFF00", "#0000FF", "#161616"]) {
      const vars = accentVars(hex, theme);
      expect(contrast(rgb(vars["--accent"]!), surface), `${hex} ${theme}`).toBeGreaterThan(2.09);
      expect(contrast(rgb(vars["--accent-text"]!), surface), `${hex} ${theme}`).toBeGreaterThan(4.49);
      expect(contrast(rgb(vars["--accent-solid"]!), surface), `${hex} ${theme}`).toBeGreaterThan(2.99);
    }
  }
});

test("colours used before, without the presets", () => {
  expect(withRecent(["#111111", "#222222"], "#222222")).toEqual(["#222222", "#111111"]);
  expect(withRecent(["#111111"], PRESETS[3]!)).toEqual(["#111111"]);
  expect(withRecent(Array.from({ length: 12 }, (_, i) => `#0000${10 + i}`), "#ABCDEF")).toHaveLength(12);
});
