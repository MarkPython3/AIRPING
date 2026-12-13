"use client";

import { memo, useEffect, useRef, useState } from "react";
import { ArrowDown, ArrowUpRight, Download, Pause, Play } from "lucide-react";
import Brand from "./Brand";
import Crowd, { clamp, ease } from "./Crowd";
import ChatScreen from "./phone/ChatScreen";
import SosScreen from "./phone/SosScreen";
import { QR_PATH, QR_SIZE } from "./qr";
import TrySos from "./try/TrySos";
import { scenes, sceneIndex, STEP, type Scene, type SceneId } from "./story";
import { mono, sans } from "./fonts";
import "./phone/phone.css";
import "./pitch.css";

const lastChapter = scenes.length - 1;
const art = "/pitch/v2";
const NEXT = sceneIndex("next");
const WHY = sceneIndex("why");
const ILLUSTRATIVE: SceneId[] = ["network", "next", "why"];

function Opening({ position, reduced }: { position: number; reduced: boolean }) {
  const enteringMesh = ease((position - .16) / .86);
  const closing = ease((position - (lastChapter - .43)) / .43);
  const opacity = reduced ? .32 : 1 - enteringMesh + closing * .22;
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

/** What the phone shows, for screen readers: the recreated screens themselves are decorative. */
const PRODUCT_TEXT: Partial<Record<SceneId, string>> = {
  messages: "On Mara’s phone the message goes from Sending to Delivered; it appears on Ioana’s phone in between.",
  sos: "On the phone: holding SOS fills the ring, then the screen reads SOS active, then The organizers have it.",
  organizers: "The organizer dashboard: an SOS banner for Mara, Medical, a pin at a simulated spot on the festival map, and a Send help button.",
  help: "On the phone: Progress moves through Sent, Organizers have it, Help on the way and Resolved.",
};

function Product({ id, local, emphasis, inline = false }: { id: SceneId; local: number; emphasis: number; inline?: boolean }) {
  const phase = ease((local - .17) / .65);
  const style = (inline ? {} : { opacity: emphasis, "--phase": phase }) as React.CSSProperties;
  const cls = `pitch-product ${inline ? "pitch-product-inline" : ""}`;
  if (id === "messages") {
    const receiving = local >= .6;
    return (
      <div className={`${cls} pitch-chat`} data-focus={receiving ? "receiver" : "sender"} style={style} aria-hidden="true">
        <figure className="pitch-phone pitch-phone-sender">
          <ChatScreen side="sender" local={local} />
          <figcaption>Mara <span className={local >= .83 ? "is-live" : ""}>{local >= .83 ? "Delivered" : local >= .3 ? "Sending" : "Typing"}</span></figcaption>
        </figure>
        <figure className="pitch-phone pitch-phone-receiver">
          <ChatScreen side="receiver" local={local} />
          <figcaption>Ioana <span className={local >= .65 ? "is-live" : ""}>{local >= .65 ? "Received" : "Out of range"}</span></figcaption>
        </figure>
      </div>
    );
  }
  if (id === "sos" || id === "help") {
    // sos:  the ring fills (.10 to .42), the live screen takes over, and the step turns to
    //       "Organizers have it" when the canvas packet reaches Festival HQ (.74).
    // help: the return packet lands at .46, then Help on the way (.5) and Resolved (.74).
    const hold = id === "sos" ? clamp((local - .10) / .32) : 1;
    const active = id === "sos" ? ease((local - .43) / .05) : 1;
    const step = id === "sos" ? (local < .74 ? 0 : 1) : local < .5 ? 1 : local < .74 ? 2 : 3;
    const caption = id === "sos"
      ? (local < .43 ? "Hold 2 seconds" : step === 0 ? "Sent" : "Organizers have it")
      : ["Sent", "Organizers have it", "Help on the way", "Resolved"][step];
    return (
      <div className={`${cls} pitch-sos`} style={style} aria-hidden="true">
        <figure className="pitch-phone">
          <SosScreen hold={hold} active={active} step={step} />
          <figcaption>Participant <span className={step >= 1 ? "is-live" : ""}>{caption}</span></figcaption>
        </figure>
      </div>
    );
  }
  if (id === "organizers") {
    // The real dashboard, captured with one staged SOS from a local fake stream. The focus
    // follows the alert: banner, then the pin on the map, then Send help.
    const selected = local < .38 ? 0 : local < .64 ? 1 : 2;
    return (
      <figure className={`${cls} pitch-console`} style={style} aria-hidden="true">
        <div className="pitch-browser">
          <div className="pitch-browser-bar">
            <span className="pitch-browser-dots"><i /><i /><i /></span>
            <span className="pitch-browser-url">airping1.vercel.app/dashboard</span>
            <span className="pitch-browser-live"><i />Live</span>
          </div>
          <div className="pitch-console-image">
            <div className="pitch-console-shot">
              <img src={art + "/dashboard.webp"} alt="" width="1600" height="1000" decoding="async" />
              {!inline && [0, 1, 2].map((frame) => (
                <span key={frame} className={`pitch-console-frame pitch-console-frame-${frame}`} style={{ opacity: selected === frame ? 1 : 0 }} />
              ))}
            </div>
          </div>
        </div>
        <figcaption>
          <span className="pitch-console-focus">
            {["SOS banner", "Pin on the map", "Send help"].map((item, i) =>
              <span className={selected === i && !inline ? "is-selected" : ""} key={item}>{item}</span>
            )}
          </span>
          <span>Real dashboard · staged SOS · map spot and crowd simulated</span>
        </figcaption>
      </figure>
    );
  }
  return null;
}

function StatusChip({ status }: { status: Scene["status"] }) {
  if (!status) return null;
  return <span className={`pitch-status pitch-status-${status}`}>{status === "real" ? "Live demo" : "Concept"}</span>;
}

function Install({ downloadUrl, apkSize }: { downloadUrl: string | null; apkSize: string }) {
  return (
    <div className="pitch-install">
      <div className="pitch-install-actions">
        <a className="pitch-cta pitch-cta-primary" href={downloadUrl ?? "/airping.apk"} download="AirPing.apk">
          <Download size={19} strokeWidth={2.2} aria-hidden="true" />
          <span>Download for Android<small>APK · {apkSize} · Android 8+</small></span>
        </a>
        <a className="pitch-cta" href="/dashboard">
          <span>Open the dashboard<small>Organizer console, no login</small></span>
          <ArrowUpRight size={19} aria-hidden="true" />
        </a>
      </div>
      <figure className="pitch-qr">
        <svg viewBox={`-2 -2 ${QR_SIZE + 4} ${QR_SIZE + 4}`} role="img" aria-label="QR code linking to the AirPing APK download">
          <rect x="-2" y="-2" width={QR_SIZE + 4} height={QR_SIZE + 4} rx="3" fill="#f5f5f6" />
          <path d={QR_PATH} fill="#000" shapeRendering="crispEdges" />
        </svg>
        <figcaption>Scan to install<span>on your phone</span></figcaption>
      </figure>
    </div>
  );
}

const Copy = memo(function Copy({ scene: s, index: i, reduced, visible, reveal, offset, assembly, downloadUrl, apkSize }: {
  scene: Scene; index: number; reduced: boolean; visible: boolean; reveal: number; offset: number; assembly: number;
  downloadUrl: string | null; apkSize: string;
}) {
  const Heading = i === 0 ? "h1" : "h2";
  const describe = PRODUCT_TEXT[s.id];
  const final = ease((assembly - .45) / .55);
  return (
    <section id={reduced ? s.id : undefined} aria-label={s.label} aria-hidden={!visible}
      className={`pitch-copy pitch-copy-${s.layout}`} data-id={s.id}
      style={reduced ? undefined : {
        opacity: visible ? reveal : 0,
        visibility: visible ? "visible" : "hidden",
        pointerEvents: visible && reveal > .8 ? "auto" : "none",
        transform: `translate3d(0, ${offset}px, 0)`,
      }}>
      {(s.eyebrow || s.status) && (
        <div className="pitch-eyebrow">
          {s.eyebrow && <span className="pitch-eyebrow-text">{s.eyebrow}</span>}
          <StatusChip status={s.status} />
        </div>
      )}
      <Heading className="pitch-title">{s.title.split("\n").map((line, n) =>
        <span key={line} className={n === 1 && (s.layout === "hero" || s.layout === "final") ? "pitch-soft" : ""}>{line}</span>
      )}</Heading>
      <p className="pitch-body">{s.body}</p>
      {s.note && <p className="pitch-note">{s.note}</p>}
      {s.id === "sos" && <a className="pitch-try-link" href="#try">Try it in your browser<ArrowDown size={15} aria-hidden="true" /></a>}
      {describe && <p className="pitch-sr">{describe}</p>}
      {reduced && <Product id={s.id} local={1} emphasis={1} inline />}
      {i === lastChapter && (
        <div className="pitch-final" inert={!reduced && reveal < .82}
          style={reduced ? undefined : { opacity: final, transform: `translateY(${(1 - final) * 14}px)` }}>
          <Install downloadUrl={downloadUrl} apkSize={apkSize} />
          <a className="pitch-try-link" href="#try">No phones at hand? Try the SOS loop here<ArrowDown size={15} aria-hidden="true" /></a>
          <p className="pitch-proof">
            <span><i />Tested end to end on two Android phones</span>
            <span>Bluetooth and Wi-Fi mesh, no SIM</span>
            <span>Live SOS loop to the organizer dashboard</span>
          </p>
        </div>
      )}
    </section>
  );
});

export default function Pitch({ downloadUrl, apkSize = "15 MB" }: { downloadUrl: string | null; apkSize?: string }) {
  const track = useRef<HTMLDivElement>(null);
  const stage = useRef<HTMLDivElement>(null);
  const progress = useRef(0);
  const [position, setPosition] = useState(0);
  const [systemReduced, setSystemReduced] = useState(false);
  // "Pause motion": for jurors who are sensitive to motion but haven't set the OS preference.
  const [paused, setPaused] = useState(false);
  const reduced = systemReduced || paused;
  const still = useRef(false);
  const reanchor = useRef<() => void>(() => {});
  const index = Math.min(lastChapter, Math.round(position));
  const scene = scenes[index];
  const local = clamp(position - index + .5);
  const emphasis = ease((.5 - Math.abs(index - position)) / .22);

  useEffect(() => {
    const media = matchMedia("(prefers-reduced-motion: reduce)");
    const preference = () => setSystemReduced(media.matches);
    preference();
    media.addEventListener("change", preference);
    try { if (localStorage.getItem("airping-motion") === "paused") setPaused(true); } catch { /* private mode */ }
    let frame = 0;
    let previousTime = 0;
    let displayed = progress.current;
    let shown = -1;
    let jump = true;
    let width = innerWidth;
    let height = innerHeight;
    const render = (time: number) => {
      frame = 0;
      if (!track.current || !stage.current || still.current) return;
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
      // Skip React work for sub-pixel changes: nothing on screen would move.
      if (Math.abs(displayed - shown) > .0004 || displayed === target) {
        shown = displayed;
        setPosition(displayed);
      }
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
    // Android's URL bar changes the height as you scroll. Only a real resize re-anchors.
    let resizeTimer = 0;
    const resize = () => {
      clearTimeout(resizeTimer);
      resizeTimer = window.setTimeout(() => {
        const real = innerWidth !== width || Math.abs(innerHeight - height) > 120;
        width = innerWidth;
        height = innerHeight;
        if (real) jumpToAnchor(); else update();
      }, 150);
    };
    reanchor.current = jumpToAnchor;
    const key = (event: KeyboardEvent) => {
      if (event.altKey || event.metaKey || event.ctrlKey ||
          (event.target instanceof HTMLElement && event.target.closest("a, button, input, textarea, select, [contenteditable=true]"))) return;
      // Past the stage (the SOS sandbox below it), the keys scroll the page as usual.
      if (!track.current || track.current.getBoundingClientRect().bottom < innerHeight * .6) return;
      const current = Math.round(progress.current);
      let next: number | undefined;
      if (["ArrowRight", "PageDown"].includes(event.key)) next = Math.min(lastChapter, current + 1);
      if (["ArrowLeft", "PageUp"].includes(event.key)) next = Math.max(0, current - 1);
      if (event.key === "Home") next = 0;
      if (event.key === "End") next = lastChapter;
      if (next === undefined || still.current) return;
      event.preventDefault();
      jump = true;
      document.getElementById(scenes[next].id)?.scrollIntoView({ behavior: "instant" });
      history.replaceState(null, "", `#${scenes[next].id}`);
      update();
    };
    update();
    // Warm the organizer capture once the page is idle, so the browser frame never opens empty.
    const warm = () => { const img = new Image(); img.decoding = "async"; img.src = `${art}/dashboard.webp`; };
    const canIdle = typeof requestIdleCallback === "function";
    const idle = canIdle ? requestIdleCallback(warm, { timeout: 2500 }) : setTimeout(warm, 1200) as unknown as number;
    addEventListener("scroll", update, { passive: true });
    addEventListener("resize", resize);
    addEventListener("hashchange", jumpToAnchor);
    addEventListener("keydown", key);
    return () => {
      cancelAnimationFrame(frame);
      clearTimeout(resizeTimer);
      if (canIdle) cancelIdleCallback(idle); else clearTimeout(idle);
      media.removeEventListener("change", preference);
      removeEventListener("scroll", update);
      removeEventListener("resize", resize);
      removeEventListener("hashchange", jumpToAnchor);
      removeEventListener("keydown", key);
    };
  }, []);

  // Switching between the stage and the long-form keeps the juror on the same scene.
  const shownScene = useRef<SceneId>("signal");
  shownScene.current = scene.id;
  useEffect(() => {
    if (still.current === reduced) return;
    still.current = reduced;
    const id = shownScene.current;
    requestAnimationFrame(() => {
      if (id !== "signal") document.getElementById(id)?.scrollIntoView({ behavior: "instant" });
      reanchor.current();
    });
  }, [reduced]);
  const togglePause = () => {
    const next = !paused;
    setPaused(next);
    try { localStorage.setItem("airping-motion", next ? "paused" : "on"); } catch { /* private mode */ }
  };

  const terrain = reduced ? 0 : Math.max(0, 1 - Math.min(Math.abs(position - NEXT), Math.abs(position - WHY)) * 1.4) * .3;

  return (
    <main className={`pitch pitch-v2 ${sans.variable} ${mono.variable}`} data-reduced={reduced}>
      <a className="pitch-skip" href="#connected">Skip to download and dashboard</a>
      <header className="pitch-header">
        <a href="#signal" aria-label="AirPing, back to the start"><Brand /></a>
        <span className="pitch-edition">Festival Connectivity · NIBIRU 2027</span>
        <nav className="pitch-nav" aria-label="Site">
          <a className="pitch-nav-link pitch-nav-try" href="#try">Try SOS</a>
          <a className="pitch-nav-link" href="/dashboard">Dashboard</a>
          <a className="pitch-nav-cta" href="#connected">Get the app</a>
        </nav>
      </header>
      {paused && (
        <p className="pitch-paused">
          <span>Motion is paused. Every scene is below, in order.</span>
          <button type="button" onClick={togglePause}><Play size={14} aria-hidden="true" />Play motion</button>
        </p>
      )}
      <div className="pitch-track" ref={track} style={{ "--steps": STEP * lastChapter + 1 } as React.CSSProperties}>
        {!reduced && scenes.map((s, i) => <div key={s.id} id={s.id} className="pitch-anchor" style={{ top: `calc(var(--stage-height) * ${i * STEP})` }} />)}
        <div className="pitch-stage" ref={stage} data-scene={scene.id}>
          <div className="pitch-art" aria-hidden="true">
            <Opening position={position} reduced={reduced} />
            <img className="pitch-terrain" src="/pitch/higgsfield-terrain.webp" alt="" decoding="async" loading="lazy"
              style={{ opacity: terrain, visibility: terrain > 0 ? "visible" : "hidden", transform: `scale(${1 + ease(position - NEXT) * .07})` }} />
          </div>
          <div className="pitch-visual"><Crowd position={position} reduced={reduced} /></div>
          {!reduced && <Product id={scene.id} local={local} emphasis={emphasis} />}
          <div className="pitch-copy-stack">
            {scenes.map((s, i) => {
              const visible = reduced || i === index;
              const assembly = i === lastChapter ? ease((position - (lastChapter - .24)) / .24) : 1;
              // Hidden scenes get constant props, so memo skips them while you scroll.
              return (
                <Copy key={s.id} scene={s} index={i} reduced={reduced} visible={visible}
                  reveal={reduced ? 1 : visible ? emphasis * assembly : 0}
                  offset={visible ? (i - position) * 48 : 0}
                  assembly={visible ? assembly : 0}
                  downloadUrl={downloadUrl} apkSize={apkSize} />
              );
            })}
          </div>
          <nav className="pitch-rail" aria-label="Pitch chapters">
            {scenes.map((s, i) => (
              <a href={`#${s.id}`} key={s.id} aria-current={index === i ? "step" : undefined}
                aria-label={`${i + 1}. ${s.label}`} title={`${s.label} · ${s.time}`}>
                <span className="pitch-rail-label">{s.label}{s.status && <em className={`is-${s.status}`}>{s.status === "real" ? "Live demo" : "Concept"}</em>}</span>
                <span className="pitch-rail-dash" />
              </a>
            ))}
          </nav>
          <footer className="pitch-footer">
            {index === lastChapter
              ? <a href="#signal">Back to start</a>
              : <a href={`#${scenes[index + 1].id}`}><ArrowDown size={16} aria-hidden="true" /><span>Next · {scenes[index + 1].label}</span></a>}
            <span className="pitch-footer-label">{ILLUSTRATIVE.includes(scene.id) ? "Animation illustrates routing" : ""}</span>
            <span className="pitch-footer-end">
              <button type="button" className="pitch-pause" onClick={togglePause} aria-label="Pause motion" title="Pause motion">
                <Pause size={13} aria-hidden="true" /><span>Pause motion</span>
              </button>
              <span className="pitch-counter">{index + 1} / {scenes.length}</span>
            </span>
          </footer>
          <div className="pitch-progress" style={{ transform: `scaleX(${position / lastChapter})` }} />
        </div>
      </div>
      <TrySos reduced={reduced} downloadUrl={downloadUrl} apkSize={apkSize} />
    </main>
  );
}
