import { type CSSProperties, useEffect, useRef } from "react";

/** `onChange` hears of every step, `onDone` of the last one. */
export function Slider({ label, value, min, max, text, className = "", onChange, onDone }: {
  label: string; value: number; min: number; max: number; text?: string; className?: string; onChange(value: number): void; onDone?(value: number): void;
}) {
  const input = useRef<HTMLInputElement>(null);
  const done = useRef(onDone);
  done.current = onDone;
  // React knows the event for a value that is settled only as one for each step.
  useEffect(() => {
    const element = input.current!;
    const settled = () => done.current?.(element.valueAsNumber);
    element.addEventListener("change", settled);
    return () => element.removeEventListener("change", settled);
  }, []);
  return (
    <input
      ref={input} type="range" className={`nk-slider ${className}`} aria-label={label} aria-valuetext={text} min={min} max={max} value={value}
      style={{ "--at": (value - min) / (max - min) } as CSSProperties} onChange={(e) => onChange(e.target.valueAsNumber)}
    />
  );
}

/** A slider below its name, with what it stands at. */
export const SliderRow = (props: Parameters<typeof Slider>[0] & { text: string }) => (
  <div className="nk-slide">
    <span><span className="nk-title">{props.label}</span><span>{props.text}</span></span>
    <Slider {...props} />
  </div>
);
