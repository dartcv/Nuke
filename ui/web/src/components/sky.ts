/** A colour as its three channels. */
export type Rgb = readonly [number, number, number];

export interface Sky {
  /** Overhead, where white text stands, and above the hills. */
  top: Rgb;
  horizon: Rgb;
  isDay: boolean;
  /** How far the sun or the moon is on its way from the left to the right, 0 to 1. */
  way: number;
}

const hex = (value: number): Rgb => [value >> 16, (value >> 8) & 255, value & 255];

/** The sky at some minutes of the day; between them it changes evenly. */
const TIMES: [minute: number, top: Rgb, horizon: Rgb][] = ([
  [0, 0x0a1128, 0x22315e], [300, 0x141c40, 0x3c4a7e], [375, 0x2c3b73, 0xe29a7c], [480, 0x1a528c, 0x94bdd8], [720, 0x155193, 0x82b7e0],
  [960, 0x1b528b, 0xaec4d2], [1065, 0x34407c, 0xf0a067], [1140, 0x26295c, 0xb4657a], [1230, 0x111a3b, 0x34416f], [1440, 0x0a1128, 0x22315e],
] as const).map(([minute, top, horizon]) => [minute, hex(top), hex(horizon)]);

const DAWN = 360;
const DUSK = 1080;

const between = (a: Rgb, b: Rgb, part: number) => a.map((from, i) => Math.round(from + (b[i]! - from) * part)) as unknown as Rgb;

/** `minute` is of the day, 0 to 1439. */
export function skyAt(minute: number): Sky {
  const next = TIMES.findIndex(([at]) => at > minute);
  const [from, top, horizon] = TIMES[next - 1]!;
  const [to, nextTop, nextHorizon] = TIMES[next]!;
  const part = (minute - from) / (to - from);
  const isDay = minute >= DAWN && minute < DUSK;
  const way = isDay ? (minute - DAWN) / (DUSK - DAWN) : ((minute - DUSK + 1440) % 1440) / (1440 - DUSK + DAWN);
  return { top: between(top, nextTop, part), horizon: between(horizon, nextHorizon, part), isDay, way };
}

const MONTH = 29.530588853;
const NEW_MOON = Date.UTC(2000, 0, 6, 18, 14);

/** How old the moon is, as a part of its month: 0 is the new moon and 0.5 the full one. Right to about half a day. */
export function moonAge(time: number): number {
  const age = ((time - NEW_MOON) / 86_400_000 / MONTH) % 1;
  return age < 0 ? age + 1 : age;
}

/** The lit part of a moon with the radius `r` around 0, as an SVG path, as the north sees it: it grows from the right. */
export function moonPath(age: number, r: number): string {
  const grows = age < 0.5;
  const edge = Math.cos(2 * Math.PI * age) * r;
  const [limb, back] = grows ? [1, edge > 0 ? 0 : 1] : [0, edge > 0 ? 1 : 0];
  return `M0,${-r}A${r},${r} 0 0,${limb} 0,${r}A${Math.abs(edge).toFixed(2)},${r} 0 0,${back} 0,${-r}Z`;
}

/** The date by the Chinese calendar, as the WebView writes it; null where it does not know that calendar. */
export function lunarDate(date: Date, locale: string): string | null {
  const format = new Intl.DateTimeFormat(`${locale}-u-ca-chinese`, { dateStyle: "long" });
  if (format.resolvedOptions().calendar !== "chinese") return null;
  return format.formatToParts(date).filter((p) => p.type === "month" || p.type === "day").map((p) => p.value).join("");
}
