import type { CSSProperties } from "react";

/** A picture behind all pages. `blur` in px, `dim` 0 to 1. The style sheet makes pages and cards let it through while there is one. */
export const Wallpaper = ({ src, blur, dim }: { src: string; blur: number; dim: number }) => (
  <div className="nk-wallpaper" style={{ "--blur": `${blur}px`, "--dim": dim } as CSSProperties}><img src={src} alt="" /></div>
);
