/** A damped spring as Compose's `spring(dampingRatio, stiffness)` moves it. The damping ratio must be below 1. */
export class Spring {
  velocity = 0;
  private readonly decay: number;
  private readonly frequency: number;

  constructor(public value: number, public target: number, damping: number, stiffness: number) {
    this.decay = damping * Math.sqrt(stiffness);
    this.frequency = Math.sqrt(stiffness * (1 - damping * damping));
  }

  /** Exact for any step, so a dropped frame changes nothing. */
  step(seconds: number) {
    const { decay, frequency } = this;
    const from = this.value - this.target;
    const swing = (this.velocity + decay * from) / frequency;
    const fade = Math.exp(-decay * seconds);
    const cos = Math.cos(frequency * seconds);
    const sin = Math.sin(frequency * seconds);
    this.value = this.target + fade * (from * cos + swing * sin);
    this.velocity = fade * (this.velocity * cos - (decay * swing + frequency * from) * sin);
  }

  jump(to: number) {
    this.value = this.target = to;
    this.velocity = 0;
  }

  /** Whether what is left to move, now or later, is below `threshold`. */
  rests(threshold: number): boolean {
    return Math.abs(this.value - this.target) < threshold && Math.abs(this.velocity) < threshold * this.frequency;
  }
}

export const reducedMotion = () => matchMedia("(prefers-reduced-motion: reduce)").matches;

/** Calls `frame` with the seconds since the last one until it returns false. Returns the function that stops it. */
export function animate(frame: (seconds: number) => boolean): () => void {
  let last = performance.now();
  let id = requestAnimationFrame(function tick(now) {
    const seconds = Math.max(0, now - last) / 1000;
    last = now;
    if (frame(seconds)) id = requestAnimationFrame(tick);
  });
  return () => cancelAnimationFrame(id);
}
