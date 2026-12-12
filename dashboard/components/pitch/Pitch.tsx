"use client";

import { useEffect, useRef, useState } from "react";
import { ArrowDown, ArrowUpRight, Download, MoveRight } from "lucide-react";
import Brand from "./Brand";
import Crowd from "./Crowd";
import { scenes, STEP } from "./story";
import "./pitch.css";

export default function Pitch({ downloadUrl }: { downloadUrl: string | null }) {
  const track = useRef<HTMLDivElement>(null);
  const progress = useRef(0);
  const [position, setPosition] = useState(0);
  const [reduced, setReduced] = useState(false);
  const index = Math.min(8, Math.round(position));

  useEffect(() => {
    const media = matchMedia("(prefers-reduced-motion: reduce)");
    const preference = () => setReduced(media.matches);
    preference();
    media.addEventListener("change", preference);
    let frame = 0;
    const update = () => {
      cancelAnimationFrame(frame);
      frame = requestAnimationFrame(() => {
        if (!track.current) return;
        const value = Math.max(0, Math.min(8, -track.current.getBoundingClientRect().top / (innerHeight * STEP)));
        progress.current = value;
        setPosition(value);
      });
    };
    const key = (event: KeyboardEvent) => {
      if (event.altKey || event.metaKey || event.ctrlKey || event.target instanceof HTMLInputElement || event.target instanceof HTMLButtonElement || event.target instanceof HTMLAnchorElement) return;
      const current = Math.round(progress.current);
      let next: number | undefined;
      if (["ArrowRight", "PageDown"].includes(event.key)) next = Math.min(8, current + 1);
      if (["ArrowLeft", "PageUp"].includes(event.key)) next = Math.max(0, current - 1);
      if (event.key === "Home") next = 0;
      if (event.key === "End") next = 8;
      if (next !== undefined && !media.matches) {
        event.preventDefault();
        document.getElementById(scenes[next].id)?.scrollIntoView({ behavior: "instant" });
        history.replaceState(null, "", `#${scenes[next].id}`);
      }
    };
    update();
    addEventListener("scroll", update, { passive: true });
    addEventListener("resize", update);
    addEventListener("keydown", key);
    return () => { cancelAnimationFrame(frame); media.removeEventListener("change", preference); removeEventListener("scroll", update); removeEventListener("resize", update); removeEventListener("keydown", key); };
  }, []);

  return <main className="pitch" data-reduced={reduced}>
    <a className="pitch-skip" href="#connected">Skip to download and organizer access</a>
    <header className="pitch-header">
      <a href="#signal" aria-label="AirPing home"><Brand /></a>
      <span className="pitch-edition">OFF-GRID BY DESIGN <span> / </span> HACKSTAGE 2026</span>
      <a className="pitch-header-link" href="#connected">Get connected <ArrowUpRight size={15} /></a>
    </header>
    <div className="pitch-track" ref={track}>
      {!reduced && scenes.map((scene, i) => <div key={scene.id} id={scene.id} className="pitch-anchor" style={{ top: `${i * STEP * 100}svh` }} />)}
      <div className="pitch-stage">
        <div className="pitch-art" aria-hidden="true">
          <img src="/pitch/higgsfield-festival.webp" alt="" width="2048" height="1152" fetchPriority="high" style={{ opacity: reduced ? .2 : Math.max(0, 1 - position / 1.3) * .65 + Math.max(0, position - 7.5) * .22, transform: `scale(${1.03 - Math.min(position, 1) * .03})` }} />
          <img src="/pitch/higgsfield-studio.webp" alt="" width="2048" height="1152" decoding="async" style={{ opacity: reduced ? 0 : Math.max(0, 1 - Math.min(Math.abs(position - 2), Math.abs(position - 6))) * .65 }} />
          <img src="/pitch/higgsfield-terrain.webp" alt="" width="2048" height="1152" decoding="async" style={{ opacity: reduced ? 0 : Math.max(0, 1 - Math.min(Math.abs(position - 4), Math.abs(position - 5))) * .6 }} />
        </div>
        <div className="pitch-visual"><Crowd progress={progress} reduced={reduced} />
          <div className="pitch-coordinate" style={{ opacity: index === 8 ? 0 : 1 }}>COSTINEȘTI, RO <span>43°57′ N / 28°38′ E</span></div>
          <div className="pitch-visual-caption">{index === 0 ? "CONVENTIONAL NETWORK / UNAVAILABLE" : index === 8 ? "PEOPLE ARE THE INFRASTRUCTURE" : "ILLUSTRATIVE NETWORK / NOT LIVE TELEMETRY"}</div>
        </div>
        <div className="pitch-copy-stack">
          {scenes.map((scene, i) => {
            const visible = reduced || i === index;
            const opacity = reduced ? 1 : Math.max(0, 1 - Math.abs(position - i) * 2.6);
            return <section key={scene.id} id={reduced ? scene.id : undefined} aria-label={scene.label} aria-hidden={!visible} className={`pitch-copy pitch-copy-${i}`} style={{ opacity, visibility: visible ? "visible" : "hidden", pointerEvents: visible ? "auto" : "none", transform: reduced ? undefined : `translateY(${(i - position) * 28}px)` }}>
              <div className="pitch-eyebrow"><span />{scene.eyebrow}</div>
              <h1 className="pitch-title">{scene.title.split("\n").map((line, n) => <span key={line} className={n === 1 && (i === 0 || i === 8) ? "pitch-soft" : ""}>{line}</span>)}</h1>
              <p className="pitch-body">{scene.body}</p>
              {i === 8 ? <div className="pitch-actions">
                <a className="pitch-button pitch-button-primary" href={downloadUrl ?? "/download"}><Download size={17} />Download for Android</a>
                <a className="pitch-button" href="/organizer-login">Organizer Login<ArrowUpRight size={17} /></a>
                {!downloadUrl && <span className="pitch-availability">APK release pending · download setup details available</span>}
              </div> : null}
              <p className="pitch-note">{scene.note}</p>
            </section>;
          })}
        </div>
        <div className="pitch-product" data-scene={index} aria-hidden="true" style={{ opacity: Math.max(0, 1 - Math.abs(position - index) * 2.6) }}>
          {index === 2 && <figure className="pitch-phone"><img src="/pitch/chat.webp" alt="" /><figcaption>ANDROID / REAL UI / DEMO CONVERSATION</figcaption></figure>}
          {index === 6 && <figure className="pitch-phone"><img src="/pitch/sos.webp" alt="" /><figcaption>ANDROID / REAL SOS SCREEN</figcaption></figure>}
          {index === 7 && <figure className="pitch-console"><img src="/pitch/dashboard.webp" alt="" /><figcaption>ORGANIZER CONSOLE / SIMULATED CROWD</figcaption></figure>}
        </div>
        <nav className="pitch-rail" aria-label="Pitch chapters">{scenes.map((scene, i) => <a href={`#${scene.id}`} key={scene.id} aria-current={index === i ? "step" : undefined} aria-label={`${i + 1}. ${scene.label}`} title={`${scene.label} · ${scene.time}`}><span className="pitch-rail-label">{scene.label}</span><span className="pitch-rail-dash" /></a>)}</nav>
        <footer className="pitch-footer"><a href={`#${scenes[Math.min(8, index + 1)].id}`}><ArrowDown size={16} /><span>{index === 8 ? "THE NETWORK STARTS WITH YOU" : "SCROLL TO CONNECT"}</span></a><span className="pitch-counter">{String(index + 1).padStart(2, "0")} <span>/ 09</span><MoveRight size={18}/></span><span className="pitch-footer-guide">YOU SET THE PACE <span>↔ CHAPTERS</span></span></footer>
        <div className="pitch-progress" style={{ transform: `scaleX(${position / 8})` }} />
      </div>
    </div>
  </main>;
}
