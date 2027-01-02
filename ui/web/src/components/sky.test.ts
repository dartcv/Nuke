import { expect, test } from "vitest";
import { lunarDate, moonAge, moonPath, type Rgb, skyAt } from "./sky";

const light = (rgb: Rgb) => {
  const [r, g, b] = rgb.map((c) => c / 255).map((c) => (c <= 0.04045 ? c / 12.92 : ((c + 0.055) / 1.055) ** 2.4));
  return 0.2126 * r! + 0.7152 * g! + 0.0722 * b!;
};

test("white can be read on the sky at any time", () => {
  for (let minute = 0; minute < 1440; minute++) {
    const { top, horizon } = skyAt(minute);
    // The last line of text ends where a third of the way to the horizon is done, as in app.css.
    const under = top.map((c, i) => c + (horizon[i]! - c) / 3) as unknown as Rgb;
    expect(1.05 / (light(under) + 0.05), `minute ${minute}`).toBeGreaterThan(4.5);
  }
});

test("the sun and the moon take turns", () => {
  expect([0, 360, 720, 1079, 1080, 1439].map((m) => skyAt(m).isDay)).toEqual([false, true, true, true, false, false]);
  expect([360, 720, 1080, 0].map((m) => skyAt(m).way)).toEqual([0, 0.5, 0, 0.5]);
});

test("the moon has the age of its month", () => {
  // A full moon and a new one of the year 2026.
  expect(moonAge(Date.UTC(2026, 0, 3, 10))).toBeCloseTo(0.5, 1);
  const young = moonAge(Date.UTC(2026, 1, 17, 12));
  expect(Math.min(young, 1 - young)).toBeLessThan(0.03);
  expect(moonAge(0)).toBeGreaterThanOrEqual(0);
});

test("the lit part grows from the right and goes to the left", () => {
  expect(moonPath(0.125, 10)).toBe("M0,-10A10,10 0 0,1 0,10A7.07,10 0 0,0 0,-10Z");
  expect(moonPath(0.375, 10)).toBe("M0,-10A10,10 0 0,1 0,10A7.07,10 0 0,1 0,-10Z");
  expect(moonPath(0.625, 10)).toBe("M0,-10A10,10 0 0,0 0,10A7.07,10 0 0,0 0,-10Z");
  expect(moonPath(0.875, 10)).toBe("M0,-10A10,10 0 0,0 0,10A7.07,10 0 0,1 0,-10Z");
});

test("the date of the Chinese calendar", () => {
  // The new year of 2026, and a day in a month that the year 2025 has twice: 正月初一 and 闰六月初六.
  expect(lunarDate(new Date(2026, 1, 17, 12), "zh-CN")).toBe("\u6b63\u6708\u521d\u4e00");
  expect(lunarDate(new Date(2025, 6, 30, 12), "zh-CN")).toBe("\u95f0\u516d\u6708\u521d\u516d");
});
