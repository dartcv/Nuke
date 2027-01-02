import { expect, test } from "vitest";
import type { DialogContent } from "../bridge/protocol";
import { digitsOf, isIncomplete } from "./Question";

const plain: DialogContent = { title: "", text: "", items: [], limit: 0, sections: [], note: "", input: null, peers: null, buttons: [] };
const input = { hint: "", text: "", maxLength: 9, lines: 1, mayBeEmpty: false, pin: false };

test("the main button waits for what the dialog asks for", () => {
  expect(isIncomplete(plain, [], "", [])).toBe(false);
  expect(isIncomplete({ ...plain, limit: 2 }, [], "", [])).toBe(true);
  expect(isIncomplete({ ...plain, limit: 2 }, [1], "", [])).toBe(false);
  expect(isIncomplete({ ...plain, input }, [], " ", [])).toBe(true);
  expect(isIncomplete({ ...plain, input: { ...input, mayBeEmpty: true } }, [], "", [])).toBe(false);
  const peers = { groups: true, official: false, limit: 2, chosen: [] };
  expect([[], ["a"], ["a", "b"], ["a", "b", "c"]].map((picked) => isIncomplete({ ...plain, peers }, [], "", picked))).toEqual([true, false, false, true]);
  expect(isIncomplete({ ...plain, input, peers }, [], "", ["a"])).toBe(true);
});

test("a PIN is so many digits and nothing else", () => {
  const pin = { ...input, maxLength: 6, pin: true };
  expect(["", "12345", "123456"].map((typed) => isIncomplete({ ...plain, input: pin }, [], typed, []))).toEqual([true, true, false]);
  expect(digitsOf("1 2-3a٤4")).toBe("1234");
});
