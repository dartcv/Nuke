/**
 * Gathers ids into requests of up to `size`, one at a time, and asks for each id once. The latest ids go first: they are what
 * the user sees after scrolling on.
 */
export function inBatches(size: number, load: (ids: string[]) => Promise<void>) {
  const asked = new Set<string>();
  let waiting: string[] = [];
  let isBusy = false;
  const work = async () => {
    // The rows that come into view together ask one after the other.
    await new Promise((go) => setTimeout(go, 30));
    while (waiting.length > 0) await load(waiting.splice(-size)).catch(() => {}); // Who gets no picture keeps the letter.
    isBusy = false;
  };
  return {
    want(id: string) {
      if (asked.has(id)) return;
      asked.add(id);
      waiting.push(id);
      if (isBusy) return;
      isBusy = true;
      void work();
    },
    stop() {
      for (const id of waiting) asked.delete(id);
      waiting = [];
    },
  };
}
