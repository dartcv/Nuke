import { expect, test } from "vitest";
import type { Feature } from "../bridge/protocol";
import { byCategory } from "./Home";

const feature = (id: string, category: string) => ({ id, category }) as Feature;

test("categories in the order of the home page, unknown ones last and empty ones not at all", () => {
  const features = [feature("a", "other"), feature("b", "new"), feature("c", "chat"), feature("d", "moments"), feature("e", "chat")];
  expect(byCategory(features).map(([c, some]) => [c, ...some.map((f) => f.id)])).toEqual([["chat", "c", "e"], ["moments", "d"], ["other", "a"], ["new", "b"]]);
});
