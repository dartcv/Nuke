import type { TrayFile, TrayPack, TrayState } from "../bridge/protocol";

const face = (hue: number, mouth: string) => `data:image/svg+xml,${encodeURIComponent(
  `<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 100 100"><path d="M22 36L18 8L42 22H58L82 8L78 36Q92 54 82 74Q70 92 50 92T18 74Q8 54 22 36Z" fill="hsl(${hue} 80% 72%)" stroke="hsl(${hue} 45% 30%)" stroke-width="4"/>`
  + `<circle cx="36" cy="50" r="5"/><circle cx="64" cy="50" r="5"/><path d="${mouth}" fill="none" stroke="#000" stroke-width="4" stroke-linecap="round"/></svg>`,
)}`;
const MOUTHS = ["M40 66Q50 76 60 66", "M40 72Q50 62 60 72", "M42 68H58", "M42 66Q50 84 58 66Z"];

/** The files of a tray, with pictures or lengths of their own, in place of TrayCalls.kt. */
export function mockTray(isVoice: boolean, isEmpty: boolean, changed: () => void) {
  const names = isVoice ? ["早上好", "哈哈哈哈", "收到，马上来", "2026-12-31 23.59.58", "生日歌", "你在干嘛", "背景音乐 这个名字非常非常长，一行放不下", "晚安"] : Array.from({ length: 26 }, (_, i) => `IMG_${i}`); // i18n-ignore
  const files = (pack: string, some: string[]): TrayFile[] => some.map((name) => ({ id: pack ? `${pack}/${name}` : name, name }));
  let packs: TrayPack[] = isEmpty ? [{ id: "", files: [] }] : [
    { id: "", files: files("", names) }, { id: "猫猫", files: files("猫猫", names.slice(0, 5)) }, { id: "打工人", files: files("打工人", names.slice(3, 6)) }, { id: "节日祝福", files: [] }, // i18n-ignore
  ];
  const state: Omit<TrayState, "packs"> = { shown: "", switches: isVoice ? { double_tap: true, close_after: false } : { double_tap: true, close_after: false, large: false } };
  const number = (id: string) => [...id].reduce((sum, c) => (sum * 31 + c.charCodeAt(0)) % 9973, 7);
  const look = (id: string) => (isVoice ? 1000 + (number(id) % 62) * 1000 : face((number(id) * 47) % 360, MOUTHS[number(id) % 4]!));
  const moved = (ids: string[], to: string | null) => {
    const some = packs.flatMap((p) => p.files).filter((f) => ids.includes(f.id));
    packs = packs.map((p) => ({ ...p, files: [...(p.id === to ? files(p.id, some.map((f) => f.name)) : []), ...p.files.filter((f) => !ids.includes(f.id))] }));
  };
  return (params: { action: string; files: string[]; file: string; pack: string; name: string; key: string; on: boolean }): unknown => {
    const { action, name, pack } = params;
    switch (action) {
      case "pictures": case "lengths": return Object.fromEntries(params.files.map((id) => [id, look(id)]));
      case "play": return look(params.file);
      case "send": case "stop": console.info(action, params.file); return null;
      case "show": state.shown = pack; return null;
      case "switch": state.switches = { ...state.switches, [params.key]: params.on }; return null;
      case "add": moved([], null); packs = packs.map((p) => (p.id === pack ? { ...p, files: [...files(pack, [`new ${p.files.length}`]), ...p.files] } : p)); changed(); return null;
      case "move": moved(params.files, pack); break;
      case "remove": moved(params.files, null); break;
      case "rename": packs = packs.map((p) => ({ ...p, files: p.files.map((f) => (f.id === params.file ? files(p.id, [name])[0]! : f)) })); break;
      case "add_pack": packs = [...packs, { id: name, files: [] }]; state.shown = name; break;
      case "rename_pack": packs = packs.map((p) => (p.id === pack ? { id: name, files: files(name, p.files.map((f) => f.name)) } : p)); state.shown = name; break;
      case "remove_pack": packs = packs.filter((p) => p.id !== pack); state.shown = ""; break;
    }
    return { ...state, packs };
  };
}
