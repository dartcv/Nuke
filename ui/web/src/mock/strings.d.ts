declare module "virtual:strings" {
  const strings: Record<"zh-Hans" | "zh-Hant" | "en", Record<string, string>>;
  export default strings;
}
