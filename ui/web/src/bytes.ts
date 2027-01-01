// Bytes as people write them, for the page with raw requests.

/** What a request may carry (docs/08). */
export const MAX_BODY = 4 << 20;

/** Spaces and line breaks do not count. Null when it is not hex. */
export function parseHex(text: string): Uint8Array | null {
  const digits = text.replace(/\s+/g, "");
  if (digits.length % 2 !== 0 || /[^0-9a-f]/i.test(digits)) return null;
  return Uint8Array.from({ length: digits.length / 2 }, (_, i) => parseInt(digits.slice(i * 2, i * 2 + 2), 16));
}

/** Also without the "=" at the end. Null when it is not Base64. */
export function parseBase64(text: string): Uint8Array | null {
  try {
    return Uint8Array.from(atob(text), (c) => c.charCodeAt(0));
  } catch {
    return null;
  }
}

export const toHex = (bytes: Uint8Array): string => Array.from(bytes, (b) => b.toString(16).padStart(2, "0")).join("");

export function toBase64(bytes: Uint8Array): string {
  let text = "";
  // All at once would be too many arguments.
  for (let i = 0; i < bytes.length; i += 8192) text += String.fromCharCode(...bytes.subarray(i, i + 8192));
  return btoa(text);
}

const MARK = "\u0001int:";

/**
 * A protobuf message written as JSON, for protocol.proto_encode. JavaScript cannot hold every 64-bit number, and ids of WeChat
 * are such, so those that it would round become {"$varint":"…"}. Null when it is not a JSON object.
 */
export function parseMessage(text: string): object | null {
  const marked = text.replace(/"(?:[^"\\]|\\.)*"|-?\d+(?:\.\d+)?(?:[eE][+-]?\d+)?/g, (token) =>
    /^-?[1-9]\d*$/.test(token) && !Number.isSafeInteger(Number(token)) ? JSON.stringify(MARK + token) : token);
  try {
    const message: unknown = JSON.parse(marked, (key, value: unknown) => {
      if (typeof value !== "string" || !value.startsWith(MARK)) return value;
      const digits = value.slice(MARK.length);
      // Inside of {"$fixed64": …} and the like the number stands as text by itself.
      return key.startsWith("$") ? digits : { $varint: digits };
    });
    return typeof message === "object" && message !== null && !Array.isArray(message) ? message : null;
  } catch {
    return null;
  }
}
