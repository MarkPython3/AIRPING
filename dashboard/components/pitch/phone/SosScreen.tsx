import type { ReactNode } from "react";
import PhoneFrame, { TabBar } from "./PhoneFrame";

const R = 98; // inner ring radius in dp (224 / 2 - 14), as in HoldSosButton
// DemoSteps in SosProgress.kt: label and caption.
const STEPS = [
  ["Sent", "Hopping phone to phone"],
  ["Organizers have it", "Reached Festival HQ over the mesh"],
  ["Help on the way", "An organizer is coming to you"],
  ["Resolved", "Closed by the organizers"],
] as const;
const TIMES = ["22:45", "22:45", "22:46", "22:52"];
const ELAPSED = ["0:04 since SOS", "0:09 since SOS", "1:12 since SOS", "Closed after 7:30"];
const HEADLINE = ["SOS active", "SOS active", "Help is coming", "Resolved"];
const SUBLINE = [
  "Looking for a path to the organizers…",
  "The organizers have it.",
  "Stay where you are if it’s safe.",
  "The organizers closed your SOS.",
];

/**
 * SosScreen.kt as a pure function of scroll state.
 *   hold   0..1  how far the 2 s hold has got (ink rises from the centre, the arc closes)
 *   active 0..1  cross-fade from the hold screen to the live SOS screen
 *   step   0..3  Sent, Organizers have it, Help on the way, Resolved
 */
const clamp01 = (value: number) => Math.min(1, Math.max(0, value));

/** The live wiring for the "Try the SOS loop" sandbox. Without it the screen is a picture. */
export type SosLive = {
  /** The real button, laid over the hold ring. */
  holdButton: ReactNode;
  pressed: boolean;
  category: string;
  onCategory: (category: "Not sure" | "Medical" | "Security" | "Other") => void;
  onStop: () => void;
  /** Clock time for each reached step. */
  times: (string | null)[];
  elapsed: string;
  clock: string;
  /** Drawn over the whole screen, e.g. the keyboard confirmation dialog. */
  overlay?: ReactNode;
};

const PILLS = ["Not sure", "Medical", "Security", "Other"] as const;

export default function SosScreen({ hold, active, step, live }: { hold: number; active: number; step: number; live?: SosLive }) {
  const fill = 1 - (1 - hold) * (1 - hold);
  // One screen at a time: the hold screen is gone before the live one appears, so their
  // texts never sit on top of each other mid-transition.
  const outgoing = Math.max(0, 1 - active * 2);
  const incoming = Math.max(0, active * 2 - 1);
  const holding = live ? live.pressed : hold > 0 && hold < 1;
  const category = live?.category ?? "Medical";
  const resolved = step >= 3;
  const arc = 2 * Math.PI * 109.5;

  return (
    <PhoneFrame className="ph-sos" interactive={!!live} clock={live?.clock}>
      <div className="ph-page">
        <div className="ph-title">
          <h3>Emergency SOS</h3>
          <p>Ask the organizers for help, even with no signal.</p>
        </div>

        <div className="ph-sos-swap">
          <div className="ph-sos-ready" inert={active > .5} style={{ opacity: outgoing, transform: `scale(${1 + active * .02})` }}>
            <div className="ph-hold" style={{ transform: `scale(${holding ? .96 : 1})` }}>
              <svg viewBox="0 0 224 224">
                <circle cx="112" cy="112" r="111.5" className="ph-hold-hair" />
                <circle cx="112" cy="112" r={R} className="ph-hold-ring" />
                {hold > 0 && <circle cx="112" cy="112" r={R * fill} className="ph-hold-ink" />}
                {hold > 0 && (
                  <circle cx="112" cy="112" r="109.5" className="ph-hold-arc"
                    strokeDasharray={`${arc * hold} ${arc}`} transform="rotate(-90 112 112)" />
                )}
              </svg>
              <span className="ph-hold-label" aria-hidden={live ? true : undefined}><b>SOS</b><small>Hold 2 seconds</small></span>
              {hold > 0 && (
                <span className="ph-hold-label is-inverse" aria-hidden="true"
                  style={{ clipPath: `circle(calc(var(--dp) * ${(R * fill).toFixed(2)}) at 50% 50%)` }}>
                  <b>SOS</b><small>Hold 2 seconds</small>
                </span>
              )}
              {live?.holdButton}
            </div>
            <p className="ph-disclaimer">Delivery isn’t guaranteed. If you can, call 112.</p>
            {live ? (
              <div className="ph-pills" role="group" aria-label="What’s wrong">
                {PILLS.map((pill) => (
                  <button type="button" key={pill} className={pill === category ? "is-on" : ""}
                    aria-pressed={pill === category} onClick={() => live.onCategory(pill)}>{pill}</button>
                ))}
              </div>
            ) : (
              <div className="ph-pills">
                {PILLS.map((pill) => <span key={pill} className={pill === category ? "is-on" : ""}>{pill}</span>)}
              </div>
            )}
            <div className="ph-stat ph-stat-gap"><span>Phones nearby</span><i aria-hidden="true" /><b>2</b></div>
          </div>

          <div className="ph-sos-active" inert={active < .5} style={{ opacity: incoming, transform: `scale(${.98 + active * .02})` }}>
            <div className="ph-sos-state">
              <svg className={`ph-radar ${resolved ? "" : "is-live"}`} viewBox="0 0 72 72" aria-hidden="true">
                <circle cx="36" cy="36" r="35.3" />
                <circle cx="36" cy="36" r="23.8" />
                <circle cx="36" cy="36" r="12.2" />
                {!resolved && <circle cx="36" cy="36" r="35" className="ph-radar-wave" />}
                <circle cx="36" cy="36" r="2.5" className="ph-radar-dot" />
              </svg>
              <div>
                <h4>{HEADLINE[step]}</h4>
                <p className={step === 1 || step === 2 ? "is-signal" : ""}>{SUBLINE[step]}</p>
                <time className="ph-elapsed">{live ? live.elapsed : ELAPSED[step]}</time>
              </div>
            </div>
            <div className="ph-group">Progress</div>
            <div className="ph-timeline">
              {STEPS.map(([label, caption], i) => {
                const reached = i <= step;
                const current = i === step && !resolved;
                return (
                  <div key={label} className={`ph-tl-row ${reached ? "is-reached" : ""} ${current ? "is-current" : ""}`}>
                    <div className="ph-tl-rail" aria-hidden="true">
                      {i < STEPS.length - 1 && (
                        <i className="ph-tl-line"><b style={{ transform: `scaleY(${clamp01(step - i)})` }} className={resolved ? "is-done" : ""} /></i>
                      )}
                      <span className="ph-tl-dot" />
                    </div>
                    <div className="ph-tl-text"><span>{label}</span><small>{caption}</small></div>
                    {reached && <time>{live ? live.times[i] : TIMES[i]}</time>}
                  </div>
                );
              })}
            </div>
            <div className="ph-stat ph-stat-first"><span>Type</span><b className="is-mute">{category}</b></div>
            <div className="ph-stat"><span>Phones nearby</span><i aria-hidden="true" /><b>2</b></div>
            {live
              ? <button type="button" className="ph-ink-button" onClick={live.onStop}>{resolved ? "Done" : "Stop SOS"}</button>
              : <div className="ph-ink-button">{resolved ? "Done" : "Stop SOS"}</div>}
          </div>
        </div>
      </div>
      <TabBar selected="SOS" live={active > .5 && !resolved ? ["Nearby", "SOS"] : ["Nearby"]} />
      {live?.overlay}
    </PhoneFrame>
  );
}
