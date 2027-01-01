import { createContext, useCallback, useContext, useEffect, useRef, useState } from "react";

/** Registers what the back key closes first, and returns the function that takes it back. The app provides it. */
export const LayerContext = createContext<(close: () => void) => () => void>(() => () => undefined);

/** The back key calls the newest `close` while `active`. */
export function useLayer(close: () => void, active = true) {
  const push = useContext(LayerContext);
  const latest = useRef(close);
  latest.current = close;
  useEffect(() => (active ? push(() => latest.current()) : undefined), [push, active]);
}

/** Leaving takes `ms`, for the animation; `gone` runs after it. */
export function useLeave(gone: () => void, ms: number): [leaving: boolean, leave: () => void] {
  const [leaving, setLeaving] = useState(false);
  const latest = useRef(gone);
  latest.current = gone;
  useEffect(() => {
    if (!leaving) return;
    const timer = setTimeout(() => latest.current(), ms);
    return () => clearTimeout(timer);
  }, [leaving, ms]);
  return [leaving, useCallback(() => setLeaving(true), [])];
}
