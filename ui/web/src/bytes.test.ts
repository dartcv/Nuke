import { expect, test } from "vitest";
import { parseBase64, parseHex, parseMessage, toBase64, toHex } from "./bytes";

const bytes = (...b: number[]) => Uint8Array.from(b);

test("hex both ways", () => {
  expect(parseHex("0aFf\n 00")).toEqual(bytes(10, 255, 0));
  expect(parseHex("")).toEqual(bytes());
  expect(toHex(bytes(10, 255, 0))).toBe("0aff00");
  for (const wrong of ["0", "0a f", "0x0a", "zz", "0a,ff"]) expect(parseHex(wrong), wrong).toBeNull();
});

test("Base64 both ways", () => {
  expect(parseBase64("Cv8A")).toEqual(bytes(10, 255, 0));
  expect(parseBase64(" Cv\n8= ")).toEqual(bytes(10, 255));
  expect(parseBase64("Cv8")).toEqual(bytes(10, 255));
  expect(parseBase64("")).toEqual(bytes());
  for (const wrong of ["C", "Cv8*", "Cv-_"]) expect(parseBase64(wrong), wrong).toBeNull();
  const long = Uint8Array.from({ length: 100_000 }, (_, i) => i % 251);
  expect(parseBase64(toBase64(long))).toEqual(long);
});

test("numbers that JavaScript would round are kept", () => {
  expect(parseMessage('{"1": 7, "2": -3, "3": "7412345678901234567"}')).toEqual({ 1: 7, 2: -3, 3: "7412345678901234567" });
  expect(parseMessage('{"1": 7412345678901234567, "2": [1, -9223372036854775808], "3": {"4": 18446744073709551615}}'))
    .toEqual({ 1: { $varint: "7412345678901234567" }, 2: [1, { $varint: "-9223372036854775808" }], 3: { 4: { $varint: "18446744073709551615" } } });
  expect(parseMessage('{"1": {"$fixed64": 7412345678901234567}}')).toEqual({ 1: { $fixed64: "7412345678901234567" } });
  expect(parseMessage('{"1": "a \\" 7412345678901234567"}')).toEqual({ 1: 'a " 7412345678901234567' });
});

test("a message is a JSON object", () => {
  for (const wrong of ["", "{", "[1]", "7", "null", '{"1": 01}', '{"1": 07412345678901234567}']) expect(parseMessage(wrong), wrong).toBeNull();
  expect(parseMessage("{}")).toEqual({});
});
