import type { DialogContent } from "../bridge/protocol";

type Sections = DialogContent["sections"];

/** The rows with `query` in the label or the value; all of a section whose title has it. */
export function search(sections: Sections, query: string): Sections {
  const wanted = query.trim().toLowerCase();
  const has = (text: string) => text.toLowerCase().includes(wanted);
  return sections.map((s) => (has(s.title) ? s : { ...s, rows: s.rows.filter((row) => row.some(has)) })).filter((s) => s.rows.length > 0);
}
