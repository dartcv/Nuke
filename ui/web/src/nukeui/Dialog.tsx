import { type ReactNode, useEffect, useLayoutEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { Button } from "./basics";
import { useLayer, useLeave } from "./layers";

export interface Action {
  text: string;
  tone?: "accent" | "danger";
  disabled?: boolean;
  /** The dialog closes after it, unless it answers false. */
  run?(): void | boolean | Promise<boolean>;
}

/** The page is dimmed while any dialog is open, so one that follows another does not make it blink. */
let open = 0;
function dim(by: 1 | -1) {
  open += by;
  document.body.toggleAttribute("data-dim", open > 0);
}

/**
 * Back and a tap beside it close the dialog; with `keep` only back and its buttons do.
 * `behind` hides it, with its state, while another one stands in for it.
 */
export function Dialog({ title, onClose, actions, keep, behind, children }: {
  title: string; onClose(): void; actions: Action[]; keep?: boolean; behind?: boolean;
  /** As a function it gets what closes the dialog. */
  children?: ReactNode | ((leave: () => void) => ReactNode);
}) {
  const [leaving, leave] = useLeave(onClose, 150);
  const [busy, setBusy] = useState(false);
  const panel = useRef<HTMLDivElement>(null);
  useLayer(leave);
  useLayoutEffect(() => {
    if (leaving) return;
    dim(1);
    return () => dim(-1);
  }, [leaving]);
  useEffect(() => {
    const before = document.activeElement as HTMLElement | null;
    panel.current?.focus();
    return () => before?.focus({ preventScroll: true });
  }, []);
  const run = async (action: Action) => {
    setBusy(true);
    const stays = (await action.run?.()) === false;
    setBusy(false);
    if (!stays) leave();
  };
  return createPortal(
    <div className="nk-scrim" data-leaving={leaving || undefined} data-behind={behind || undefined} onClick={(e) => !keep && e.target === e.currentTarget && leave()}>
      <div className="nk-dialog" role="dialog" aria-modal="true" aria-label={title} tabIndex={-1} ref={panel}>
        <h2>{title}</h2>
        <div className="nk-body">{typeof children === "function" ? children(leave) : children}</div>
        {actions.length > 0 && (
          <div className="nk-actions">
            {actions.map((a) => <Button key={a.text} tone={a.tone} disabled={a.disabled || busy} onClick={() => void run(a)}>{a.text}</Button>)}
          </div>
        )}
      </div>
    </div>,
    document.body,
  );
}
