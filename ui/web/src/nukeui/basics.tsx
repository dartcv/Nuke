import { Children, type CSSProperties, Fragment, type ReactNode, type Ref } from "react";
import { Icon, type IconName } from "./Icon";

export type Tone = "accent" | "danger" | "success" | "warning" | "text-2";
const toned = (tone: Tone) => ({ "--tone": `var(--${tone})` }) as CSSProperties;

/** A titled card. `lines` draws separators between its rows that start so many px from the left. */
export function Group({ title, lines, children }: { title?: string; lines?: number; children: ReactNode }) {
  const items = Children.toArray(children);
  return (
    <section className="nk-group">
      {title && <h2>{title}</h2>}
      <div className="nk-card">
        {lines === undefined ? items : items.map((item, i) => (
          <Fragment key={i}>{i > 0 && <div className="nk-line" style={{ marginLeft: lines }} />}{item}</Fragment>
        ))}
      </div>
    </section>
  );
}

export interface RowProps {
  title: string;
  subtitle?: string | null | false;
  icon?: ReactNode;
  /** Under the texts. */
  more?: ReactNode;
  tail?: ReactNode;
  /** Behind a divider, with clicks of its own. */
  aside?: ReactNode;
  disabled?: boolean;
  /** Makes the row a switch or a checkbox; `tail` only shows it. */
  checked?: boolean;
  role?: "switch" | "checkbox";
  expanded?: boolean;
  onClick?(): void;
}

export function Row({ title, subtitle, icon, more, tail, aside, disabled, checked, role, expanded, onClick }: RowProps) {
  const content = (
    <>
      {icon}
      <span className="nk-text">
        <span className="nk-title">{title}</span>
        {subtitle && <span className="nk-sub">{subtitle}</span>}
        {more && <span className="nk-more">{more}</span>}
      </span>
      {tail}
    </>
  );
  const off = disabled || undefined;
  const main = onClick ? (
    <button
      type="button" className="nk-row" data-press data-off={off} disabled={disabled} onClick={onClick}
      role={role} aria-checked={role && checked} aria-expanded={expanded} aria-haspopup={expanded === undefined ? undefined : "listbox"}
    >{content}</button>
  ) : <div className="nk-row" data-off={off}>{content}</div>;
  return aside ? <div className="nk-split">{main}<div className="nk-aside">{aside}</div></div> : main;
}

export const Chevron = () => <Icon name="chevron" size={18} />;

/** A row that opens something, with its state before the chevron. */
export const NavRow = ({ status, ...row }: Omit<RowProps, "tail"> & { status?: ReactNode }) => (
  <Row {...row} tail={<span className="nk-tail">{status !== undefined && <span>{status}</span>}<Chevron /></span>} />
);

/** The tinted square before a row's title. */
export const Badge = ({ icon, tone = "accent" }: { icon: IconName; tone?: Tone }) => (
  <span className="nk-lead" style={toned(tone)}><Icon name={icon} size={18} /></span>
);

/** The round picture of somebody, or the first letter of the name while there is none. */
export const Avatar = ({ name, src, ref }: { name: string; src?: string | null; ref?: Ref<HTMLSpanElement> }) => (
  <span ref={ref} className="nk-lead nk-round" aria-hidden="true">{src ? <img src={src} alt="" /> : [...name.trim()][0] ?? "+"}</span>
);

const SIGNS: Record<Tone, ReactNode> = { success: <Icon name="check" size={18} />, accent: <Icon name="info" size={18} />, warning: "-", danger: "!", "text-2": "?" };

/** The same for the state of something: a tick, "-" for waiting or worth a look, "!" for broken, "?" for not known. */
export const Mark = ({ tone }: { tone: Tone }) => <span className="nk-lead" style={toned(tone)} aria-hidden="true">{SIGNS[tone]}</span>;

export const Pill = ({ tone, children }: { tone: Tone; children: ReactNode }) => <span className="nk-pill" style={toned(tone)}>{children}</span>;

export const Code = ({ children }: { children: ReactNode }) => <span className="nk-code">{children}</span>;

/** The headline of a screen. */
export function StatusCard({ title, subtitle, icon, tone, disabled, onClick }: {
  title: string; subtitle?: string; icon: IconName; tone: Tone; disabled?: boolean; onClick(): void;
}) {
  return (
    <button type="button" className="nk-status" data-press style={toned(tone)} disabled={disabled} onClick={onClick}>
      <i><Icon name={icon} /></i>
      <span className="nk-text"><b>{title}</b>{subtitle && <span>{subtitle}</span>}</span>
      <span className="nk-tail"><Chevron /></span>
    </button>
  );
}

/** Who is logged in. The avatar covers a person icon, which stays if there is none. A tap on the number is for copying it. */
export function ProfileCard({ name, id, avatar, avatarLabel, onAvatarClick, onIdClick }: {
  name: string; id: string; avatar?: string | null; avatarLabel: string; onAvatarClick(): void; onIdClick?(): void;
}) {
  return (
    <div className="nk-profile">
      <button type="button" className="nk-face" data-press aria-label={avatarLabel} onClick={onAvatarClick}>
        <Icon name="user" />{avatar && <img src={avatar} alt="" />}
      </button>
      <span className="nk-text">
        <b>{name}</b>
        {onIdClick ? <button type="button" data-press onClick={onIdClick}>{id}</button> : <span>{id}</span>}
      </span>
    </div>
  );
}

export const Empty = ({ title, children }: { title: string; children?: ReactNode }) => (
  <Group><div className="nk-empty"><b className="nk-title">{title}</b>{children && <p>{children}</p>}</div></Group>
);

export const Version = ({ children }: { children: ReactNode }) => <p className="nk-version">{children}</p>;

/** A filled button; a dialog has a row of them at its bottom. */
export function Button({ tone, disabled, onClick, children }: { tone?: "accent" | "danger"; disabled?: boolean; onClick(): void; children: ReactNode }) {
  return <button type="button" className={`nk-button ${tone ?? ""}`} data-press disabled={disabled} onClick={onClick}>{children}</button>;
}

/** The moving bar of NukeLinearProgressIndicator.kt, without its particles. `value` is 0 to 1. */
export function Progress({ value }: { value: number }) {
  const width = `${Math.round(Math.min(1, Math.max(0, value)) * 100)}%`;
  return (
    <span className="nk-progress" role="progressbar" aria-valuemin={0} aria-valuemax={100} aria-valuenow={parseInt(width)}>
      <i style={{ width }} />{value > 0 && <b style={{ left: width }} />}
    </span>
  );
}
