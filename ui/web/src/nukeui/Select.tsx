import { useLayoutEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { Row, type RowProps } from "./basics";
import { useLayer, useLeave } from "./layers";

const OVERLAP = 18;
const MARGIN = 12;

interface Box { left: number; top: number; right: number; bottom: number }
interface Size { width: number; height: number }

/** Where a menu opens for the row `anchor`: at its right end, below its middle if there is room, else above. */
export function placeMenu(anchor: Box, menu: Size, page: Size): { left: number; top: number; above: boolean } {
  const within = (value: number, size: number, limit: number) => Math.max(MARGIN, Math.min(value, limit - size - MARGIN));
  const middle = (anchor.top + anchor.bottom) / 2;
  const below = middle + OVERLAP;
  const above = middle - OVERLAP - menu.height;
  const top = below + menu.height <= page.height - MARGIN ? below
    : above >= MARGIN ? above
    : anchor.top > page.height - anchor.bottom ? Math.max(above, MARGIN) : within(below, menu.height, page.height);
  return { left: within(anchor.right - menu.width, menu.width, page.width), top, above: top < anchor.top };
}

interface Options<V extends string> { value: V; options: { value: V; text: string }[]; onChange(value: V): void }

/** A row that shows one of several choices and opens a menu of them. */
export function SelectRow<V extends string>({ value, options, onChange, ...row }: Omit<RowProps, "tail" | "aside" | "onClick"> & Options<V>) {
  const anchor = useRef<HTMLDivElement>(null);
  const [open, setOpen] = useState(false);
  return (
    <div ref={anchor}>
      <Row
        {...row} expanded={open} onClick={() => setOpen(true)}
        tail={(
          <span className="nk-choice">
            {options.find((o) => o.value === value)?.text ?? value}
            <svg className="nk-caret" viewBox="0 0 14 14" aria-hidden="true"><path d="M3.5 5.300L7 8.700L10.500 5.300" /></svg>
          </span>
        )}
      />
      {open && <Menu anchor={anchor.current!} label={row.title} value={value} options={options} onChange={onChange} onClose={() => setOpen(false)} />}
    </div>
  );
}

function Menu<V extends string>({ anchor, label, value, options, onChange, onClose }: Options<V> & { anchor: HTMLElement; label: string; onClose(): void }) {
  const [leaving, leave] = useLeave(onClose, 120);
  const menu = useRef<HTMLDivElement>(null);
  useLayer(leave);
  useLayoutEffect(() => {
    const element = menu.current!;
    const size = { width: element.offsetWidth, height: element.offsetHeight };
    const { left, top, above } = placeMenu(anchor.getBoundingClientRect(), size, { width: innerWidth, height: innerHeight });
    Object.assign(element.style, { left: `${left}px`, top: `${top}px` });
    if (above) element.dataset.above = "";
    const chosen = element.querySelector<HTMLElement>("[aria-selected=true]");
    if (chosen) element.scrollTop = chosen.offsetTop - size.height / 2;
    chosen?.focus({ preventScroll: true });
    return () => anchor.querySelector("button")?.focus({ preventScroll: true });
  }, [anchor]);
  return createPortal(
    <div className="nk-away" data-leaving={leaving || undefined} onClick={leave}>
      <div className="nk-menu" role="listbox" aria-label={label} ref={menu}>
        {options.map((o) => (
          <button key={o.value} type="button" data-press role="option" aria-selected={o.value === value} onClick={() => onChange(o.value)}>
            {o.text}
            {o.value === value && <svg className="nk-tick" viewBox="0 0 18 18" aria-hidden="true"><path d="M4 9.400L7.600 13L14 5" /></svg>}
          </button>
        ))}
      </div>
    </div>,
    document.body,
  );
}
