"use client";

import { useEffect, useRef, useState } from "react";
import { ArrowDown, ArrowUpRight, Download } from "lucide-react";
import Brand from "./Brand";
import Crowd, { clamp, ease } from "./Crowd";
import { scenes, STEP } from "./story";
import "./pitch.css";

const lastChapter = scenes.length - 1;
const art = "/pitch/v2";

function Opening({ position, reduced }: { position: number; reduced: boolean }) {
  const enteringMesh = ease((position - .16) / .86);
  const closing = ease((position - 7.57) / .43);
  const opacity = reduced ? .32 : 1 - enteringMesh + closing * .28;
  // Locally decoded stills from the four-second Higgsfield shot. Direct frame
  // selection makes reverse scrubbing independent of browser video seek latency.
  const frame = Math.round(ease(position / .96) * 47);
  const sheet = Math.floor(frame / 12);
  const cell = frame % 12;

  return (
    <div className="pitch-film" style={{ opacity, transform: reduced ? undefined : `scale(${1 + enteringMesh * .055})` }}>
      <img className="pitch-poster" src="/pitch/higgsfield-festival.webp" alt="" width="1920" height="1086" fetchPriority="high" />
      {!reduced && (
        <div className="pitch-film-frame" data-frame={frame} style={{ visibility: position < 1 ? "visible" : "hidden" }}>
          {[1, 2, 3, 4].map((number, index) => (
            <img key={number} src={`${art}/festival-${number}.webp`} alt="" decoding="async"
              fetchPriority={number === 1 ? "high" : "low"}
              style={{
                visibility: index === sheet ? "inherit" : "hidden",
                transform: `translate(${-(cell % 4) * 25}%, ${-Math.floor(cell / 4) * 100 / 3}%)`,
              }} />
          ))}
        </div>
      )}
    </div>
  );
}

function Product({ index, local, emphasis }: { index: number; local: number; emphasis: number }) {
  const phase = ease((local - .17) / .65);
  if (index === 2) {
    return (
      <div className="pitch-product pitch-chat" style={{ opacity: emphasis, "--phase": phase } as React.CSSProperties} aria-hidden="true">
        <figure className="pitch-phone">
          <div className="pitch-device">
            <img src={art + "/sending.webp"} alt="" />
            <img className="pitch-shot-overlay" src={art + "/delivered.webp"} alt="" style={{ opacity: ease((local - .83) / .1) }} />
          </div>
          <figcaption>Mara <span>{local > .86 ? "Delivered" : "Sending"}</span></figcaption>
        </figure>
        <figure className="pitch-phone">
          <div className="pitch-device pitch-receiving">
            <img src={art + "/incoming.webp"} alt="" />
            <span className="pitch-message-mask" style={{ opacity: 1 - ease((local - .60) / .065) }} />
          </div>
          <figcaption>Ioana <span>{local >= .65 ? "Received" : "Waiting"}</span></figcaption>
        </figure>
      </div>
    );
  }
  if (index === 6) {
    return (
      <div className="pitch-product pitch-sos" style={{ opacity: emphasis, "--phase": phase } as React.CSSProperties} aria-hidden="true">
        <figure className="pitch-phone">
          <div className="pitch-device">
            <img src={art + "/sos.webp"} alt="" />
          </div>
          <figcaption>Android demo SOS screen</figcaption>
        </figure>
      </div>
    );
  }
  if (index === 7) {
    const selected = local < .31 ? 1 : local < .68 ? 0 : 2;
    return (
      <figure className="pitch-product pitch-console" style={{ opacity: emphasis, "--phase": phase } as React.CSSProperties} aria-hidden="true">
        <div className="pitch-console-image" data-focus={selected}>
          <img src={art + "/dashboard.webp"} alt="" />
          <div className="pitch-console-frame" />
        </div>
        <figcaption>
          <span>Beach, Please! organizer console</span>
          <span className="pitch-console-focus">
            {["Crowd heatmap", "Zone congestion", "SOS actions"].map((item, i) =>
              <span className={selected === i ? "is-selected" : ""} key={item}>{item}</span>
            )}
          </span>
          <span>Simulated crowd · staged incident</span>
        </figcaption>
      </figure>
    );
  }
  return null;
}

export default function Pitch({ downloadUrl }: { downloadUrl: string | null }) {
  const track = useRef<HTMLDivElement>(null);
  const stage = useRef<HTMLDivElement>(null);
  const progress = useRef(0);
  const [position, setPosition] = useState(0);
  const [reduced, setReduced] = useState(false);
  const index = Math.min(lastChapter, Math.round(position));
  const local = clamp(position - index + .5);
  const emphasis = ease((.5 - Math.abs(index - position)) / .22);

  useEffect(() => {
    const media = matchMedia("(prefers-reduced-motion: reduce)");
    const preference = () => setReduced(media.matches);
    preference();
    media.addEventListener("change", preference);
    let frame = 0;
    let previousTime = 0;
    let displayed = progress.current;
    let jump = true;
    const render = (time: number) => {
      frame = 0;
      if (!track.current || !stage.current || media.matches) return;
      const stageHeight = stage.current.clientHeight;
      if (!stageHeight) return;
      const target = Math.max(0, Math.min(lastChapter, -track.current.getBoundingClientRect().top / (stageHeight * STEP)));
      const elapsed = previousTime ? Math.min(34, time - previousTime) : 16;
      const distance = target - displayed;
      // Preserve direct navigation and native wheel events. Ease only the visual playhead.
      if (jump || Math.abs(distance) >= .31 || Math.abs(distance) < .0015) displayed = target;
      else displayed += distance * (1 - Math.exp(-elapsed / 24));
      jump = false;
      progress.current = target;
      setPosition(displayed);
      if (displayed !== target) {
        previousTime = time;
        frame = requestAnimationFrame(render);
      } else {
        previousTime = 0;
      }
    };
    const update = () => {
      if (!frame) frame = requestAnimationFrame(render);
    };
    const jumpToAnchor = () => {
      jump = true;
      update();
    };
    const key = (event: KeyboardEvent) => {
      if (event.altKey || event.metaKey || event.ctrlKey ||
          (event.target instanceof HTMLElement && event.target.closest("a, button, input, textarea, select, [contenteditable=true]"))) return;
      const current = Math.round(progress.current);
      let next: number | undefined;
      if (["ArrowRight", "PageDown"].includes(event.key)) next = Math.min(lastChapter, current + 1);
      if (["ArrowLeft", "PageUp"].includes(event.key)) next = Math.max(0, current - 1);
      if (event.key === "Home") next = 0;
      if (event.key === "End") next = lastChapter;
      if (next === undefined || media.matches) return;
      event.preventDefault();
      jump = true;
      document.getElementById(scenes[next].id)?.scrollIntoView({ behavior: "instant" });
      history.replaceState(null, "", `#${scenes[next].id}`);
      update();
    };
    update();
    addEventListener("scroll", update, { passive: true });
    addEventListener("resize", jumpToAnchor);
    addEventListener("hashchange", jumpToAnchor);
    addEventListener("keydown", key);
    return () => {
      cancelAnimationFrame(frame);
      media.removeEventListener("change", preference);
      removeEventListener("scroll", update);
      removeEventListener("resize", jumpToAnchor);
      removeEventListener("hashchange", jumpToAnchor);
      removeEventListener("keydown", key);
    };
  }, []);

  return (
    <main className="pitch pitch-v2" data-reduced={reduced}>
      <a className="pitch-skip" href="#connected">Skip to download and organizer access</a>
      <header className="pitch-header">
        <a href="#signal" aria-label="AirPing home"><Brand /></a>
        <span className="pitch-edition">Hackstage 2026 · Costinești</span>
        <a className="pitch-header-link" href="#connected">Get connected <ArrowUpRight size={17} /></a>
      </header>
      <div className="pitch-track" ref={track} style={{ "--steps": STEP * lastChapter + 1 } as React.CSSProperties}>
        {!reduced && scenes.map((scene, i) => <div key={scene.id} id={scene.id} className="pitch-anchor" style={{ top: `calc(var(--stage-height) * ${i * STEP})` }} />)}
        <div className="pitch-stage" ref={stage} data-scene={index}>
          <div className="pitch-art" aria-hidden="true">
            <Opening position={position} reduced={reduced} />
            <img className="pitch-studio" src="/pitch/higgsfield-studio.webp" alt="" decoding="async"
              style={{ opacity: reduced ? 0 : Math.max(0, 1 - Math.min(Math.abs(position - 2), Math.abs(position - 6)) * 1.6) * .66 }} />
            <img className="pitch-terrain" src="/pitch/higgsfield-terrain.webp" alt="" decoding="async"
              style={{ opacity: reduced ? 0 : Math.max(0, 1 - Math.min(Math.abs(position - 4), Math.abs(position - 5)) * 1.4) * .54, transform: `scale(${1 + ease(position - 4) * .09})` }} />
          </div>
          <div className="pitch-visual"><Crowd position={position} reduced={reduced} /></div>
          <Product index={index} local={local} emphasis={emphasis} />
          <div className="pitch-copy-stack">
            {scenes.map((scene, i) => {
              const visible = reduced || i === index;
              const Heading = i === 0 ? "h1" : "h2";
              const assembly = i === lastChapter ? ease((position - 7.76) / .24) : 1;
              const reveal = reduced ? 1 : emphasis * assembly;
              return (
                <section key={scene.id} id={reduced ? scene.id : undefined} aria-label={scene.label} aria-hidden={!visible}
                  className={`pitch-copy pitch-copy-${i}`}
                  style={reduced ? undefined : {
                    opacity: visible ? reveal : 0,
                    visibility: visible ? "visible" : "hidden",
                    pointerEvents: visible && reveal > .8 ? "auto" : "none",
                    transform: `translate3d(0, ${(i - position) * 55}px, 0)`,
                  }}>
                  {scene.eyebrow && <div className="pitch-eyebrow"><span />{scene.eyebrow}</div>}
                  <Heading className="pitch-title">{scene.title.split("\n").map((line, n) =>
                    <span key={line} className={n === 1 && (i === 0 || i === lastChapter) ? "pitch-soft" : ""}>{line}</span>
                  )}</Heading>
                  <p className="pitch-body">{scene.body}</p>
                  {scene.note && <p className="pitch-note">{scene.note}</p>}
                  {i === lastChapter && (
                    <div className="pitch-actions" inert={!reduced && reveal < .82}
                      style={reduced ? undefined : { opacity: ease((assembly - .52) / .48) }}>
                      <a className="pitch-button pitch-button-primary" href={downloadUrl ?? "/download"}><Download size={18} />Download for Android</a>
                      <a className="pitch-button" href="/organizer-login">Organizer Login<ArrowUpRight size={18} /></a>
                      {!downloadUrl && <span className="pitch-availability">Public APK release pending</span>}
                    </div>
                  )}
                </section>
              );
            })}
          </div>
          <nav className="pitch-rail" aria-label="Pitch chapters">
            {scenes.map((scene, i) => (
              <a href={`#${scene.id}`} key={scene.id} aria-current={index === i ? "step" : undefined}
                aria-label={`${i + 1}. ${scene.label}`} title={`${scene.label} · ${scene.time}`}>
                <span className="pitch-rail-label">{scene.label}</span><span className="pitch-rail-dash" />
              </a>
            ))}
          </nav>
          <footer className="pitch-footer">
            {index === lastChapter
              ? <a href="#signal">Back to start</a>
              : <a href={`#${scenes[index + 1].id}`}><ArrowDown size={17} /><span>Next · {scenes[index + 1].label}</span></a>}
            <span className="pitch-footer-label">{index >= 1 && index <= 6 ? "Illustrative routing" : ""}</span>
            <span className="pitch-counter">{index + 1} / {scenes.length}</span>
          </footer>
          <div className="pitch-progress" style={{ transform: `scaleX(${position / lastChapter})` }} />
        </div>
      </div>
    </main>
  );
}
