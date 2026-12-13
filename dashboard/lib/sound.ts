"use client";
// Alert sounds, made with Web Audio (no files to load).
// Browsers only let a page play sound after a click or key press, so the context is
// created and resumed from a user gesture (see armSound in components/sos/useSos.ts).

let shared: AudioContext | null = null;

/** The page's audio context, created on first use. Call from a user gesture. */
export function audioContext(): AudioContext {
  shared ??= new AudioContext();
  return shared;
}

export const soundRunning = () => shared?.state === "running";

function pulse(ctx: AudioContext, frequency: number, start: number, length: number, peak: number, type: OscillatorType) {
  const tone = ctx.createOscillator();
  const volume = ctx.createGain();
  tone.type = type;
  tone.frequency.setValueAtTime(frequency, start);
  // A short attack and an exponential release: a clear note with no click.
  volume.gain.setValueAtTime(0.0001, start);
  volume.gain.exponentialRampToValueAtTime(peak, start + 0.012);
  volume.gain.exponentialRampToValueAtTime(0.0001, start + length);
  tone.connect(volume).connect(ctx.destination);
  tone.start(start);
  tone.stop(start + length + 0.02);
  tone.onended = () => {
    tone.disconnect();
    volume.disconnect();
  };
}

/** New SOS: a two-tone call, high then low, three times (about 1.2 s). Unmistakable, not shrill. */
export function alertTone() {
  if (!soundRunning()) return;
  const ctx = shared!;
  const t = ctx.currentTime + 0.02;
  for (let i = 0; i < 3; i++) {
    pulse(ctx, 880, t + i * 0.4, 0.17, 0.16, "triangle");
    pulse(ctx, 660, t + i * 0.4 + 0.19, 0.17, 0.16, "triangle");
  }
}

/** An alert moved forward (help on the way, resolved): a soft rising two-note chime. */
export function chime() {
  if (!soundRunning()) return;
  const ctx = shared!;
  const t = ctx.currentTime + 0.02;
  pulse(ctx, 988, t, 0.35, 0.07, "sine");
  pulse(ctx, 1319, t + 0.11, 0.5, 0.07, "sine");
}
