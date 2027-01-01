import { type ReactNode, useState } from "react";

/** A title bar over a scrolling list of groups. */
export function Page({ title, back, backLabel, children }: { title: string; back?(): void; backLabel?: string; children: ReactNode }) {
  const [scrolled, setScrolled] = useState(false);
  return (
    <div className="nk-page">
      <header className="nk-bar" data-scrolled={scrolled || undefined}>
        <span>
          {back && (
            <button type="button" className="nk-back" data-press aria-label={backLabel} onClick={back}>
              <svg width="18" height="18" viewBox="0 0 18 18" aria-hidden="true"><path d="M11.240 4.320L6.760 9L11.240 13.680" /></svg>
            </button>
          )}
        </span>
        <h1>{title}</h1>
        <span />
      </header>
      <main className="nk-scroll" onScroll={(e) => setScrolled(e.currentTarget.scrollTop > 0)}><div className="nk-list">{children}</div></main>
    </div>
  );
}
