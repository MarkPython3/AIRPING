import type { Metadata } from "next";
import Link from "next/link";
import Brand from "@/components/pitch/Brand";
import { mono, sans } from "@/components/pitch/fonts";
import "@/components/pitch/pitch.css";

export const metadata: Metadata = { title: { absolute: "Page not found · AirPing" } };

/** Any unknown path: same black paper as the pitch, and the three places a juror wants to go. */
export default function NotFound() {
  return (
    <main className={`pitch pitch-access ${sans.variable} ${mono.variable}`}>
      <div className="pitch-access-film" aria-hidden="true"
        style={{ backgroundImage: "url(/pitch/v3/crowd-mesh-loop-poster.webp)" }} />
      <Link href="/" aria-label="AirPing home"><Brand /></Link>
      <div className="pitch-access-content">
        <span className="pitch-eyebrow">404 · NOT FOUND</span>
        <h1>No route to this page.</h1>
        <p>The link may be old or mistyped. Here is where everything lives.</p>
        <div className="pitch-access-actions">
          <Link className="pitch-button pitch-button-primary" href="/">The pitch</Link>
          <Link className="pitch-button" href="/dashboard">Organizer dashboard</Link>
          <Link className="pitch-button" href="/download">Download for Android</Link>
        </div>
      </div>
    </main>
  );
}
