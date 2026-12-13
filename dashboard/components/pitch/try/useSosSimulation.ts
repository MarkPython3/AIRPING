"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import { initial, reduce, type Category, type Sim, type SimEvent, type Update } from "./simulation";

// The clock for the pure simulation: applies events, starts the timers `reduce` asks for,
// and drops every pending timer on reset or unmount. Nothing here touches the network.

export function useSosSimulation() {
  const [sim, setSim] = useState<Sim>(initial);
  const state = useRef(sim);
  const timers = useRef(new Set<number>());

  const dispatch = useCallback((event: SimEvent) => {
    const { sim: next, timers: start } = reduce(state.current, event);
    if (next === state.current) return;
    state.current = next;
    setSim(next);
    for (const { delay, event: later } of start) {
      const id = window.setTimeout(() => {
        timers.current.delete(id);
        // Re-stamp with the real clock, so drift in setTimeout never reorders the steps.
        dispatch({ ...later, at: performance.now() } as SimEvent);
      }, delay);
      timers.current.add(id);
    }
  }, []);

  const clear = useCallback(() => {
    for (const id of timers.current) clearTimeout(id);
    timers.current.clear();
  }, []);

  useEffect(() => clear, [clear]);

  return {
    sim,
    send: useCallback(() => dispatch({ type: "send", at: performance.now() }), [dispatch]),
    act: useCallback((status: Update) => dispatch({ type: "action", status, at: performance.now() }), [dispatch]),
    choose: useCallback((category: Category) => dispatch({ type: "category", category }), [dispatch]),
    reset: useCallback(() => { clear(); dispatch({ type: "reset" }); }, [clear, dispatch]),
  };
}

// A soft two-tone chime when the alert lands on the console (880 then 1320 Hz). The context
// is created from the juror's own press, so browsers allow it, and it is never autoplayed.
let audio: AudioContext | null = null;

export function armChime() {
  try {
    audio ??= new AudioContext();
    if (audio.state === "suspended") void audio.resume();
  } catch {
    audio = null;
  }
}

export function chime() {
  if (!audio || audio.state !== "running") return;
  const t = audio.currentTime + .02;
  [880, 1320].forEach((frequency, i) => {
    const tone = audio!.createOscillator();
    const gain = audio!.createGain();
    tone.type = "sine";
    tone.frequency.value = frequency;
    const start = t + i * .11;
    gain.gain.setValueAtTime(.0001, start);
    gain.gain.exponentialRampToValueAtTime(.08, start + .012);
    gain.gain.exponentialRampToValueAtTime(.0001, start + .2);
    tone.connect(gain).connect(audio!.destination);
    tone.start(start);
    tone.stop(start + .22);
    tone.onended = () => { tone.disconnect(); gain.disconnect(); };
  });
}

/** A tiny haptic tick where the browser supports it (Android Chrome). */
export function tick() {
  try {
    navigator.vibrate?.(8);
  } catch {
    /* not supported */
  }
}
