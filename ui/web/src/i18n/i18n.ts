import type { StringKey } from "./keys.gen";

/** Formats like Android's getString: %1$s, %1$d, %s, %d and %%. A placeholder without its argument stays as it is. */
export function format(pattern: string, args: readonly (string | number)[]): string {
  let next = 0;
  return pattern.replace(/%(?:%|(?:(\d+)\$)?[sd])/g, (match, position?: string) => {
    if (match === "%%") return "%";
    const value = args[position ? Number(position) - 1 : next++];
    return value === undefined ? match : String(value);
  });
}

export interface Translate {
  (key: StringKey, ...args: (string | number)[]): string;
  /** For keys derived at run time, such as a feature's title. */
  find(key: string): string | undefined;
}

export function translator(strings: Record<string, string>): Translate {
  const find = (key: string) => (Object.prototype.hasOwnProperty.call(strings, key) ? strings[key] : undefined);
  return Object.assign((key: StringKey, ...args: (string | number)[]) => format(find(key) ?? key, args), { find });
}
