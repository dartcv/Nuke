import { type InputHTMLAttributes, useEffect, useRef, useState } from "react";
import { Icon, type IconName } from "./Icon";
import { Row, type RowProps } from "./basics";

/** A switch of its own, beside a row that does something else. */
export function Switch({ label, on, disabled, onChange }: { label: string; on: boolean; disabled?: boolean; onChange(on: boolean): void }) {
  return (
    <button
      type="button" className="nk-switch" data-hold data-on={on || undefined} data-off={disabled || undefined}
      role="switch" aria-checked={on} aria-label={label} disabled={disabled} onClick={() => onChange(!on)}
    />
  );
}

type Toggle = Omit<RowProps, "tail" | "aside" | "checked" | "role" | "onClick"> & { on: boolean; onChange(on: boolean): void };

/** A row that is a switch as a whole. */
export const SwitchRow = ({ on, onChange, ...row }: Toggle) => (
  <Row
    {...row} role="switch" checked={on} onClick={() => onChange(!on)}
    tail={<span className="nk-switch" data-on={on || undefined} data-off={row.disabled || undefined} />}
  />
);

export const CheckRow = ({ on, onChange, ...row }: Toggle) => (
  <Row {...row} role="checkbox" checked={on} onClick={() => onChange(!on)} tail={<span className="nk-check" data-on={on || undefined} />} />
);

interface FieldProps {
  label: string;
  value: string;
  onChange(value: string): void;
  placeholder?: string;
  icon?: IconName;
  wrong?: boolean;
  maxLength?: number;
  inputMode?: InputHTMLAttributes<HTMLInputElement>["inputMode"];
  /** Shows a button that empties the field, with this name. */
  clear?: string;
  /** Hides what is typed, until a tap on a button with this name shows it. */
  secret?: string;
}

export function TextField({ label, value, onChange, placeholder, icon, wrong, maxLength, inputMode, clear, secret }: FieldProps) {
  const input = useRef<HTMLInputElement>(null);
  const [isSeen, setSeen] = useState(false);
  return (
    <div className="nk-field" data-wrong={wrong || undefined}>
      {icon && <Icon name={icon} size={18} />}
      <input
        ref={input} type={secret && !isSeen ? "password" : "text"}
        aria-label={label} aria-invalid={wrong || undefined} value={value} placeholder={placeholder} maxLength={maxLength} inputMode={inputMode}
        autoComplete="off" spellCheck={false} onChange={(e) => onChange(e.target.value)} onKeyDown={(e) => e.key === "Enter" && e.currentTarget.blur()}
      />
      {clear && value && (
        <button type="button" className="nk-clear" data-press aria-label={clear} onClick={() => { onChange(""); input.current?.focus(); }}>
          <Icon name="close" size={18} />
        </button>
      )}
      {secret && (
        <button type="button" className="nk-clear" data-press aria-label={secret} aria-pressed={isSeen} onClick={() => { setSeen(!isSeen); input.current?.focus(); }}>
          <Icon name={isSeen ? "eyeSlash" : "eye"} size={18} />
        </button>
      )}
    </div>
  );
}

export function TextArea({ label, value, onChange, placeholder, maxLength, rows, wrong }: Pick<FieldProps, "label" | "value" | "onChange" | "placeholder" | "maxLength" | "wrong"> & { rows: number }) {
  return (
    <div className="nk-field" data-wrong={wrong || undefined}>
      <textarea
        aria-label={label} aria-invalid={wrong || undefined} value={value} placeholder={placeholder} maxLength={maxLength} rows={rows} spellCheck={false}
        onChange={(e) => onChange(e.target.value)}
      />
    </div>
  );
}

interface Choice<V extends string> { label: string; value: V; options: { value: V; text: string }[]; onChange(value: V): void }

/** One of a few short choices. */
export const Segments = <V extends string>(choice: Choice<V>) => <Strip {...choice} />;

/** The same look for the parts of a page, of which one shows at a time. */
export const Tabs = <V extends string>(choice: Choice<V>) => <Strip {...choice} tabs />;

/** The mark springs to the new choice and is stretched on its way. */
function Strip<V extends string>({ label, value, options, onChange, tabs }: Choice<V> & { tabs?: boolean }) {
  const index = options.findIndex((o) => o.value === value);
  const [moved, setMoved] = useState(0);
  const before = useRef(index);
  useEffect(() => {
    if (before.current !== index) setMoved((n) => n + 1);
    before.current = index;
  }, [index]);
  return (
    <div className="nk-segments" role={tabs ? "tablist" : "radiogroup"} aria-label={label}>
      <i style={{ width: `calc((100% - 8px) / ${options.length})`, transform: `translateX(${index * 100}%)` }}><Mover key={moved} moved={moved > 0} /></i>
      {options.map((o) => (
        <button
          key={o.value} type="button" data-press role={tabs ? "tab" : "radio"} onClick={() => onChange(o.value)}
          {...{ [tabs ? "aria-selected" : "aria-checked"]: o.value === value }}
        >{o.text}</button>
      ))}
    </div>
  );
}

/** A new element each time, which is what starts its animation again. */
const Mover = ({ moved }: { moved: boolean }) => <span data-moved={moved || undefined} />;
