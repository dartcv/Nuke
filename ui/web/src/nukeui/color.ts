import type { CSSProperties } from "react";

/** The accents of Nuke before the rewrite (core/designsystem); the first is the default. */
export const PRESETS = ["#EC4899", "#F43F5E", "#F97316", "#F59E0B", "#22C55E", "#14B8A6", "#0EA5E9", "#3B82F6", "#6366F1", "#8B5CF6", "#A855F7", "#64748B"];
export const DEFAULT_ACCENT = PRESETS[0]!;
const MAX_RECENT = 12;

type Rgb = readonly [number, number, number];
/** Degrees, and two parts of 1. */
export interface Hsv { h: number; s: number; v: number }

/** As #RRGGBB in capitals; null when it is no colour. */
export function normalizeHex(text: string): string | null {
  const digits = /^#?([0-9a-f]{3}|[0-9a-f]{6})$/i.exec(text.trim())?.[1];
  if (!digits) return null;
  return `#${digits.length === 3 ? digits.replace(/./g, "$&$&") : digits}`.toUpperCase();
}

export const toRgb = (hex: string): Rgb => [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16)) as unknown as Rgb;

export function toHsv(hex: string): Hsv {
  const [r, g, b] = toRgb(hex).map((c) => c / 255) as unknown as Rgb;
  const v = Math.max(r, g, b);
  const range = v - Math.min(r, g, b);
  const sector = range === 0 ? 0 : v === r ? ((g - b) / range + 6) % 6 : v === g ? (b - r) / range + 2 : (r - g) / range + 4;
  return { h: sector * 60, s: v === 0 ? 0 : range / v, v };
}

export function fromHsv({ h, s, v }: Hsv): string {
  const channel = (n: number) => {
    const k = (n + h / 60) % 6;
    return Math.round((v - v * s * Math.max(0, Math.min(k, 4 - k, 1))) * 255).toString(16).padStart(2, "0");
  };
  return `#${channel(5)}${channel(3)}${channel(1)}`.toUpperCase();
}

function luminance(color: Rgb): number {
  const [r, g, b] = color.map((c) => (c / 255 <= 0.03928 ? c / 255 / 12.92 : ((c / 255 + 0.055) / 1.055) ** 2.4)) as unknown as Rgb;
  return 0.2126 * r + 0.7152 * g + 0.0722 * b;
}

/** 1 to 21, as WCAG has it. */
export function contrast(a: Rgb, b: Rgb): number {
  const [low, high] = [luminance(a), luminance(b)].sort((x, y) => x - y) as [number, number];
  return (high + 0.05) / (low + 0.05);
}

/** What can be read on `hex`. */
export const onColor = (hex: string) => (luminance(toRgb(hex)) > 0.58 ? "rgb(0 0 0 / .72)" : "#fff");

/** Mixes `part` of `pole` into `color`, and more while its contrast to `surface` is below `least`. */
function step(color: Rgb, surface: Rgb, pole: number, part: number, least: number): string {
  for (let mix = part; ; mix += 0.05) {
    const mixed = color.map((c) => Math.round(c + (pole - c) * Math.min(1, mix))) as unknown as Rgb;
    if (mix >= 1 || contrast(mixed, surface) >= least) return mixed.join(" ");
  }
}

/** The variables of nukeui.css for an accent of the user's; none for the default, whose steps are made by hand there. */
export function accentVars(hex: string | null, theme: "light" | "dark"): Record<string, string> {
  if (hex === null || hex === DEFAULT_ACCENT) return {};
  const color = toRgb(hex);
  const [surface, pole, text]: [Rgb, number, number] = theme === "light" ? [[255, 255, 255], 0, 0.35] : [[22, 22, 22], 255, 0.3];
  return {
    // Moved only when it would vanish.
    "--accent": step(color, surface, pole, 0, 2.1),
    "--accent-text": step(color, surface, pole, text, 4.5),
    "--accent-solid": step(color, surface, pole, theme === "light" ? 0.25 : 0, 3),
  };
}

/** `hex` in front of the colours used before. Presets are always there. */
export const withRecent = (recent: string[], hex: string): string[] =>
  [hex, ...recent.filter((c) => c !== hex)].filter((c) => !PRESETS.includes(c)).slice(0, MAX_RECENT);

export const colored = (hex: string): CSSProperties => ({ background: hex, color: onColor(hex) });
