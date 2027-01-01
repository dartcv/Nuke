import { expect, test } from "vitest";
import { minutesOf, timeText } from "./TimeEditor";

test("a time of day in minutes, and back", () => {
  expect([0, 65, 1439].map(timeText)).toEqual(["00:00", "01:05", "23:59"]);
  expect(minutesOf("22", "30")).toBe(1350);
  expect(minutesOf("7", "5")).toBe(425);
  for (const [hour, minute] of [["24", "00"], ["12", "60"], ["", "00"], ["1", ""], ["-1", "00"], ["1.", "0"]] as const) expect(minutesOf(hour, minute)).toBeNull();
});
