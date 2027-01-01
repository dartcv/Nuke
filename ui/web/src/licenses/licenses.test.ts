import { expect, test } from "vitest";
import catalog from "../../../../gradle/libs.versions.toml?raw";
import guard from "../../../../native/guard/Cargo.lock?raw";
import risk from "../../../../native/risk/Cargo.lock?raw";
import zygisk from "../../../../native/zygisk/Cargo.lock?raw";
import sources from "../../../../native/third_party.lock.json?raw";
import npm from "../../package.json?raw";
import { type Component, COMPONENTS, licenseText, reflow } from "./index";

const all = COMPONENTS.flatMap((c) => c.items);
const named = (name: string) => all.some((c) => c.name.toLowerCase().split(", ").includes(name.toLowerCase().replace(/-dom$/, " dom")));

test("every locked C++ library is listed with its license", () => {
  const locked = Object.values((JSON.parse(sources) as { sources: Record<string, { url: string; license: string }> }).sources);
  expect(locked.length).toBeGreaterThan(0);
  for (const { url, license } of locked) expect(all.find((c) => `${c.url}.git` === url)?.license, url).toBe(license);
});

test("every crate and npm package that ends up in the module is listed", () => {
  // The rest are our own, or run at build time only: jni-sys-macros and what it needs.
  const build = ["nuke_guard", "nuke_risk", "nuke_zygisk", "jni-sys-macros", "proc-macro2", "quote", "syn", "unicode-ident"];
  const linked = [...[guard, risk, zygisk].join("\n").matchAll(/^name = "(.+)"$/gm)].map((m) => m[1]!).filter((name) => !build.includes(name));
  const bundled = Object.keys((JSON.parse(npm) as { dependencies: Record<string, string> }).dependencies);
  expect([...linked, ...bundled].filter((name) => !named(name))).toEqual([]);
  expect([...linked, ...bundled].length).toBeGreaterThan(3);
});

test("the Android libraries of the version catalog are listed, or are not in the module", () => {
  // Build plugins and test libraries, and the framework APIs, which are compiled against only.
  const outside = /^(com\.android\.tools|org\.jetbrains\.kotlin:kotlin-gradle|com\.google\.devtools\.ksp|junit:|org\.json:|de\.robv\.|io\.github\.libxposed:api)/;
  const modules = [...catalog.matchAll(/module = "(.+?)"/g)].map((m) => m[1]!).filter((module) => !outside.test(module));
  expect(modules.sort()).toEqual(["io.github.libxposed:service", "org.luckypray:dexkit"]);
  expect(["libxposed service", "DexKit"].every(named)).toBe(true);
});

test("every license has its whole text", () => {
  const starts: Record<Component["license"], RegExp> = {
    "MIT": /^Permission is hereby granted.*SOFTWARE\.$/s, "Apache-2.0": /^Apache License\nVersion 2\.0/, "LGPL-3.0": /^GNU LESSER.*GNU GENERAL PUBLIC LICENSE\nVersion 3.*END OF TERMS/s,
    "Zlib": /^This software is provided 'as-is'/, "BSD-2-Clause": /^Redistribution/, "BSD-3-Clause": /^Redistribution.*Neither the name.*DAMAGE\.$/s, "0BSD": /^Permission to use/, "Apache-2.0 WITH LLVM-exception": /^Apache License.*LLVM Exceptions/s,
  };
  for (const c of all) expect(licenseText(c), c.name).toMatch(starts[c.license]);
});

test("paragraphs are joined, headings are not", () => {
  expect(reflow("\n            TITLE\n            Version 1\n\n  a) one\n  two\n  \n three\n")).toBe("TITLE\nVersion 1\n\na) one two\n\nthree");
});
