import { expect, test } from "vitest";
import { format, translator } from "./i18n";

test("Android placeholders", () => {
  expect(format("%2$s of %1$d", [3, "a"])).toBe("a of 3");
  expect(format("%s and %d", ["x", 2])).toBe("x and 2");
  expect(format("100%% %1$s", ["ok"])).toBe("100% ok");
  expect(format("%%1$s", ["no"])).toBe("%1$s");
});

test("missing arguments stay visible", () => {
  expect(format("%1$s %2$s", ["a"])).toBe("a %2$s");
  expect(format("50% off", [])).toBe("50% off");
});

test("an argument is inserted literally", () => {
  expect(format("%1$s", ["$& %1$s"])).toBe("$& %1$s");
});

test("the translator falls back to the key", () => {
  const t = translator({ app_name: "X %1$s" });
  expect(t("app_name", 1)).toBe("X 1");
  expect(t("module_description")).toBe("module_description");
  expect(t.find("app_name")).toBe("X %1$s");
  expect(t.find("toString")).toBeUndefined();
});
