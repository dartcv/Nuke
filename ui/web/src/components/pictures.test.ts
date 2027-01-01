import { afterEach, beforeEach, expect, test, vi } from "vitest";
import { inBatches } from "./pictures";

beforeEach(() => void vi.useFakeTimers());
afterEach(() => void vi.useRealTimers());

/** What was asked for, and the way to answer the last of it. */
function asking(size: number) {
  const asked: string[][] = [];
  const answers: { ok(): void; fail(): void }[] = [];
  const batches = inBatches(size, (ids) => {
    asked.push(ids);
    return new Promise<void>((ok, fail) => answers.push({ ok, fail: () => fail(new Error("offline")) }));
  });
  return { asked, answers, ...batches };
}

test("rows that come into view together are one request, and the next waits for it", async () => {
  const { asked, answers, want } = asking(2);
  for (const id of ["a", "b", "c", "a"]) want(id);
  await vi.runAllTimersAsync();
  expect(asked).toEqual([["b", "c"]]);
  answers[0]!.ok();
  await vi.runAllTimersAsync();
  expect(asked).toEqual([["b", "c"], ["a"]]);
});

test("a failure holds up nothing, and nobody is asked for twice", async () => {
  const { asked, answers, want } = asking(1);
  want("a");
  await vi.runAllTimersAsync();
  answers[0]!.fail();
  await vi.runAllTimersAsync();
  for (const id of ["a", "b"]) want(id);
  await vi.runAllTimersAsync();
  expect(asked).toEqual([["a"], ["b"]]);
});

test("after the end only what is under way goes on", async () => {
  const { asked, answers, want, stop } = asking(1);
  for (const id of ["a", "b"]) want(id);
  await vi.runAllTimersAsync();
  stop();
  answers[0]!.ok();
  await vi.runAllTimersAsync();
  expect(asked).toEqual([["b"]]);
});
