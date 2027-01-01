import { expect, test } from "vitest";
import { search } from "./details";

const sections = [
  { title: "Author", rows: [["Name", "Ann"], ["UID", "17"]] as [string, string][] },
  { title: "Music", rows: [["Title", "Song"], ["Artist", "Anna"]] as [string, string][] },
];

test("the search looks at labels and values and keeps whole sections", () => {
  expect(search(sections, " ")).toEqual(sections);
  expect(search(sections, "AUTHOR")).toEqual([sections[0]]);
  expect(search(sections, "ann").map((s) => [s.title, s.rows])).toEqual([["Author", [["Name", "Ann"]]], ["Music", [["Artist", "Anna"]]]]);
  expect(search(sections, "uid")).toEqual([{ title: "Author", rows: [["UID", "17"]] }]);
  expect(search(sections, "x")).toEqual([]);
});
