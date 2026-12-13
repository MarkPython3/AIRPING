import type { ReactNode } from "react";

// A dark Android handset drawn in CSS. Everything inside is sized in "dp" (1/360 of the
// screen width, via container query units), so the recreated screens keep the app's real
// proportions at any size and stay crisp at any pixel density.
export default function PhoneFrame({ children, className = "", style, interactive = false, clock = "22:45" }: {
  children: ReactNode;
  className?: string;
  style?: React.CSSProperties;
  /** Decorative by default (the scene copy carries the meaning). The SOS sandbox opts in. */
  interactive?: boolean;
  clock?: string;
}) {
  return (
    <div className={`ph-shell ${className}`} style={style} aria-hidden={interactive ? undefined : true}>
      <div className="ph">
        <div className="ph-screen">
          <StatusBar clock={clock} />
          {children}
          <div className="ph-gesture" aria-hidden="true" />
        </div>
      </div>
    </div>
  );
}

/** 22:45, no service, 64% battery: the same numbers the SOS message carries. */
function StatusBar({ clock }: { clock: string }) {
  return (
    <div className="ph-status" aria-hidden="true">
      <span>{clock}</span>
      <span className="ph-camera" />
      <span className="ph-status-right">
        <svg viewBox="0 0 18 14" className="ph-nosignal">
          <path d="M1 13h2v-3H1zM5 13h2V8H5zM9 13h2V5H9zM13 13h2V1h-2z" fill="currentColor" opacity=".35" />
          <path d="M2 2l14 11" stroke="currentColor" strokeWidth="1.6" strokeLinecap="round" />
        </svg>
        <span className="ph-battery"><span style={{ width: "64%" }} /></span>
        <span>64</span>
      </span>
    </div>
  );
}

const TABS = ["Nearby", "Chats", "Network", "SOS", "Settings"] as const;

/** Words, not icons, exactly as AirPingApp.kt draws them. A green point means live. */
export function TabBar({ selected, live = [] }: { selected: (typeof TABS)[number]; live?: string[] }) {
  return (
    <div className="ph-tabs" aria-hidden="true">
      {TABS.map((tab) => (
        <span key={tab} className={tab === selected ? "is-on" : ""}>
          {tab}
          <i className={live.includes(tab) ? "is-live" : ""} />
        </span>
      ))}
    </div>
  );
}
