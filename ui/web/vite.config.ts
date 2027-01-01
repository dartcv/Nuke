import react from "@vitejs/plugin-react";
import { readFileSync } from "node:fs";
import { defineConfig, type Plugin } from "vite";
import { viteSingleFile } from "vite-plugin-singlefile";

const csp = /<meta http-equiv="Content-Security-Policy"[^>]*>/;

/** `npm run dev` only: a page with a simulated bridge, whose strings come from the Android resources. */
function mock(): Plugin {
  return {
    name: "nuke-mock",
    apply: "serve",
    // The dev server needs its websocket and separate modules.
    transformIndexHtml: (html) => html.replace(csp, "").replace("/src/main.tsx", "/src/mock/main.tsx"),
    resolveId: (id) => (id === "virtual:strings" ? "\0strings" : undefined),
    load(id) {
      if (id !== "\0strings") return undefined;
      const read = (dir: string) => {
        const xml = readFileSync(new URL(`../../i18n/src/main/res/${dir}/strings.xml`, import.meta.url), "utf8");
        const text = (s: string) => s.replace(/\\(['"])/g, "$1").replace(/&lt;/g, "<").replace(/&gt;/g, ">").replace(/&amp;/g, "&");
        return Object.fromEntries([...xml.matchAll(/<string name="(\w+)"[^>]*>([^<]*)</g)].map((m) => [m[1], text(m[2]!)]));
      };
      const en = read("values");
      const all = { en, "zh-Hans": { ...en, ...read("values-zh") }, "zh-Hant": { ...en, ...read("values-b+zh+Hant") } };
      return `export default ${JSON.stringify(all)}`;
    },
  };
}

export default defineConfig({
  plugins: [react(), mock(), viteSingleFile()],
  build: { target: "chrome80", reportCompressedSize: false },
});
