import { expect, test } from "vitest";
import { withTask } from "./PictureTasks";
import { smallest } from "./pictures";

const task = (peer: string, picture = "data:image/webp,1") => ({ peer, picture });

test("a task is added behind the last, changed in its place, or taken away", () => {
  const tasks = [task("a"), task("b"), task("c")];
  expect(withTask([], 0, task("a"))).toEqual([task("a")]);
  expect(withTask(tasks, 3, task("d")).map((t) => t.peer)).toEqual(["a", "b", "c", "d"]);
  expect(withTask(tasks, 1, task("b", "data:image/webp,2"))).toEqual([task("a"), task("b", "data:image/webp,2"), task("c")]);
  expect(withTask(tasks, 1, null).map((t) => t.peer)).toEqual(["a", "c"]);
  expect(tasks.length).toBe(3);
});

test("a picture gets worse only until it fits", () => {
  const tried: number[] = [];
  const make = (most: number) => smallest((quality) => {
    tried.push(quality);
    return "x".repeat(quality > most ? 32 * 1024 + 1 : 10);
  });
  expect(make(1).length).toBe(10);
  expect(tried.splice(0)).toEqual([0.85]);
  make(0.6);
  expect(tried.splice(0)).toEqual([0.85, 0.6]);
  make(0.3);
  expect(tried).toEqual([0.85, 0.6, 0.3]);
});
