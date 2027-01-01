import { animate, reducedMotion, Spring } from "./spring";

// The jelly click of NukeClickable.kt: what is pressed gets 4 px smaller, leans after the finger, and springs back.
// One listener serves the whole page; `data-press` marks what takes part, `data-hold` what only shows that it is held.

const SHRINK = 4;
const LEAN = 0.05;
/** A quick tap is over before anything moved. So it goes down this far before it springs back, which Nuke does not do. */
const TAP = 0.7;

/** The transform of a box that is pressed by `progress` (0 to 1) while the finger is `x`, `y` px from where it went down. */
export function pressTransform(width: number, height: number, progress: number, x: number, y: number) {
  const reach = Math.min(width, height);
  if (reach <= 0) return { x: 0, y: 0, scaleX: 1, scaleY: 1 };
  const scale = 1 - (SHRINK / height) * progress;
  const angle = Math.atan2(y, x);
  const stretch = SHRINK / height / Math.max(width, height);
  return {
    x: reach * Math.tanh((LEAN * x) / reach),
    y: reach * Math.tanh((LEAN * y) / reach),
    scaleX: scale + stretch * Math.abs(Math.cos(angle) * x) * Math.min(width / height, 1),
    scaleY: scale + stretch * Math.abs(Math.sin(angle) * y) * Math.min(height / width, 1),
  };
}

class Press {
  readonly progress = new Spring(0, 1, 0.5, 300);
  readonly x = new Spring(0, 0, 0.5, 300);
  readonly y = new Spring(0, 0, 0.5, 300);
  private readonly width: number;
  private readonly height: number;
  held = true;
  private tapped = false;

  constructor(private readonly element: HTMLElement, public startX: number, public startY: number) {
    this.width = element.offsetWidth;
    this.height = element.offsetHeight;
  }

  again(x: number, y: number) {
    this.startX = x;
    this.startY = y;
    this.held = true;
    this.tapped = false;
    this.progress.target = 1;
    this.x.jump(0);
    this.y.jump(0);
  }

  move(x: number, y: number) {
    this.x.jump(x - this.startX);
    this.y.jump(y - this.startY);
  }

  release(tap: boolean) {
    this.held = false;
    this.x.target = this.y.target = 0;
    if (tap && this.progress.value < TAP) this.tapped = true;
    else this.progress.target = 0;
  }

  /** False once it is back at rest. */
  frame(seconds: number): boolean {
    for (const spring of [this.progress, this.x, this.y]) spring.step(seconds);
    if (this.tapped && this.progress.value >= TAP) {
      this.tapped = false;
      this.progress.target = 0;
    }
    const done = !this.held && !this.tapped && this.progress.rests(0.001) && this.x.rests(0.5) && this.y.rests(0.5);
    const t = pressTransform(this.width, this.height, this.progress.value, this.x.value, this.y.value);
    this.element.style.transform = done ? "" : `translate(${t.x}px, ${t.y}px) scale(${t.scaleX}, ${t.scaleY})`;
    return !done;
  }
}

/**
 * Makes everything below `root` that is marked react to being pressed. `clicked` hears of every click on it, for a
 * vibration; `toggle` tells that it switches something. Returns the function that stops it.
 */
export function installPress(root: Document, clicked?: (toggle: boolean) => void): () => void {
  const moving = new Map<HTMLElement, Press>();
  let current: { id: number; press?: Press; hold?: HTMLElement } | null = null;
  let running = false;

  const run = () => {
    if (running) return;
    running = true;
    animate((seconds) => {
      moving.forEach((press, element) => { if (!press.frame(seconds)) moving.delete(element); });
      return (running = moving.size > 0);
    });
  };
  const release = (tap: boolean) => {
    current?.press?.release(tap);
    current?.hold?.classList.remove("held");
    current = null;
  };
  const down = (e: PointerEvent) => {
    if (!e.isPrimary || e.button !== 0 || !(e.target instanceof Element)) return;
    release(false); // the end of the last one may have been missed
    const element = e.target.closest<HTMLElement>("[data-press], [data-hold]");
    if (!element || (element as HTMLButtonElement).disabled) return;
    if (element.dataset.hold !== undefined) {
      element.classList.add("held");
      current = { id: e.pointerId, hold: element };
      return;
    }
    if (reducedMotion()) return;
    let press = moving.get(element);
    if (press) press.again(e.clientX, e.clientY);
    else moving.set(element, (press = new Press(element, e.clientX, e.clientY)));
    current = { id: e.pointerId, press };
    run();
  };
  const move = (e: PointerEvent) => {
    if (current?.id === e.pointerId) current.press?.move(e.clientX, e.clientY);
  };
  // The browser sends pointercancel when the finger starts to scroll.
  const up = (e: PointerEvent) => {
    if (current?.id === e.pointerId) release(e.type === "pointerup");
  };
  const click = (e: MouseEvent) => {
    const element = e.target instanceof Element && e.target.closest("[data-press], [data-hold]");
    if (element) clicked?.(element.matches("[role=switch], [role=checkbox]"));
  };
  root.addEventListener("click", click);
  root.addEventListener("pointerdown", down);
  root.addEventListener("pointermove", move, { passive: true });
  root.addEventListener("pointerup", up);
  root.addEventListener("pointercancel", up);
  return () => {
    root.removeEventListener("click", click);
    root.removeEventListener("pointerdown", down);
    root.removeEventListener("pointermove", move);
    root.removeEventListener("pointerup", up);
    root.removeEventListener("pointercancel", up);
  };
}
