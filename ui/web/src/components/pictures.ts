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

/** What the module takes for one picture among the settings. */
const MAX_PICTURE = 32 * 1024;

/** The middle of a picture as a square, small enough to be kept among the settings. JPEG knows no transparency. */
export async function toSquare(url: string, size: number, type: "image/jpeg" | "image/webp"): Promise<string> {
  const picture = new Image();
  picture.src = url;
  await picture.decode();
  const side = Math.min(picture.width, picture.height);
  const canvas = document.createElement("canvas");
  canvas.width = canvas.height = size;
  const pen = canvas.getContext("2d")!;
  if (type === "image/jpeg") {
    pen.fillStyle = "#fff";
    pen.fillRect(0, 0, size, size);
  }
  pen.drawImage(picture, (picture.width - side) / 2, (picture.height - side) / 2, side, side, 0, 0, size, size);
  return smallest((quality) => canvas.toDataURL(type, quality));
}

/** The best quality that fits. */
export function smallest(make: (quality: number) => string): string {
  for (const quality of [0.85, 0.6]) {
    const made = make(quality);
    if (made.length <= MAX_PICTURE) return made;
  }
  return make(0.3);
}
