import { expect, test } from "vitest";
import { argbText, parseArgb, toArgb } from "./ColorEditor";

test("a colour of Android's in the parts that the user sets", () => {
  expect(parseArgb("")).toBeNull();
  expect(parseArgb("#FF07C160")).toEqual({ hex: "#07C160", opacity: 100 });
  expect(argbText({ hex: "#07C160", opacity: 100 })).toBe("#07C160");
  expect(argbText({ hex: "#07C160", opacity: 50 })).toBe("#07C160 50%");
  for (let opacity = 0; opacity <= 100; opacity++) {
    const argb = toArgb({ hex: "#07C160", opacity });
    expect(argb).toMatch(/^#[0-9A-F]{8}$/);
    expect(parseArgb(argb)).toEqual({ hex: "#07C160", opacity });
  }
});
