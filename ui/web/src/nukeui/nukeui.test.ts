import { expect, test } from "vitest";
import { pressTransform } from "./press";
import { placeMenu } from "./Select";
import { Spring } from "./spring";

test("a spring overshoots, then rests, whatever the frame rate", () => {
  const run = (frames: number) => {
    const spring = new Spring(0, 1, 0.5, 300);
    let highest = 0;
    for (let i = 0; i < frames; i++) {
      spring.step(1 / frames);
      highest = Math.max(highest, spring.value);
    }
    return { spring, highest };
  };
  const { spring, highest } = run(120);
  expect(highest).toBeCloseTo(1.163, 2); // 1 + e^(-π ζ / √(1 - ζ²))
  expect(spring.rests(0.001)).toBe(true);
  expect(run(7).spring.value).toBeCloseTo(spring.value, 10);
});

test("a spring that passes its target does not rest yet", () => {
  const spring = new Spring(0, 1, 0.5, 300);
  spring.step((2 * Math.PI) / 3 / 15); // where it first passes the target, at speed
  expect(Math.abs(spring.value - 1)).toBeLessThan(0.01);
  expect(spring.rests(0.01)).toBe(false);
});

test("a pressed box gets 4 px lower and follows the finger less and less", () => {
  const still = pressTransform(300, 50, 1, 0, 0);
  expect(still).toEqual({ x: 0, y: 0, scaleX: 0.92, scaleY: 0.92 });
  const near = pressTransform(300, 50, 1, 40, 0);
  const far = pressTransform(300, 50, 1, 4000, 0);
  expect(near.x).toBeGreaterThan(1.9);
  expect(far.x).toBeLessThanOrEqual(50);
  expect(near.scaleX).toBeGreaterThan(still.scaleX);
  expect(near.scaleY).toBeCloseTo(still.scaleY);
  expect(pressTransform(0, 0, 1, 5, 5)).toEqual({ x: 0, y: 0, scaleX: 1, scaleY: 1 });
});

test("a menu opens below its row, above it at the end of the page, and never outside", () => {
  const page = { width: 360, height: 700 };
  const row = (top: number) => ({ left: 18, right: 342, top, bottom: top + 50 });
  const menu = { width: 160, height: 200 };
  expect(placeMenu(row(100), menu, page)).toEqual({ left: 182, top: 143, above: false });
  expect(placeMenu(row(600), menu, page)).toEqual({ left: 182, top: 407, above: true });
  expect(placeMenu(row(330), { width: 400, height: 600 }, page)).toEqual({ left: 12, top: 12, above: true });
  expect(placeMenu(row(300), { width: 160, height: 600 }, page).top).toBe(88);
});
