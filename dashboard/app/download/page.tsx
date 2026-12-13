import Link from "next/link";
import { ArrowRight, ArrowUpRight, Download as DownloadIcon } from "lucide-react";
import Brand from "@/components/pitch/Brand";
import { mono, sans } from "@/components/pitch/fonts";
import { androidDownloadUrl, apkSize } from "@/lib/download";
import "@/components/pitch/pitch.css";

export const metadata = { title: { absolute: "Download for Android · AirPing" } };

export default function Download() {
  const url = androidDownloadUrl() ?? "/airping.apk";
  return (
    <main className={`pitch pitch-access ${sans.variable} ${mono.variable}`}>
      {/* The raised phone from the SOS scene, playing quietly behind the steps. */}
      <div className="pitch-access-film" aria-hidden="true"
        style={{ backgroundImage: "url(/pitch/v3/sos-hand-loop-poster.webp)" }}>
        <video autoPlay muted loop playsInline preload="metadata" poster="/pitch/v3/sos-hand-loop-poster.webp"
          disablePictureInPicture disableRemotePlayback tabIndex={-1}>
          <source src="/pitch/v3/sos-hand-loop.mp4" type="video/mp4" />
        </video>
      </div>
      <Link href="/" aria-label="AirPing home"><Brand /></Link>
      <div className="pitch-access-content">
        <span className="pitch-eyebrow">AIRPING / ANDROID</span>
        <h1>Take the network with you.</h1>
        <p>Install it on two Android phones. AirPing asks for nearby-device permissions to find other phones; a message gets through when phones are in range.</p>
        <div className="pitch-access-actions">
          <a className="pitch-cta pitch-cta-primary" href={url} download="AirPing.apk">
            <DownloadIcon size={19} strokeWidth={2.2} aria-hidden="true" />
            <span>Download for Android<small>APK · {apkSize()} · Android 8+</small></span>
          </a>
          <Link className="pitch-cta" href="/dashboard">
            <span>Open the dashboard<small>Organizer console, no login</small></span>
            <ArrowUpRight size={19} aria-hidden="true" />
          </Link>
        </div>
        <ol className="pitch-access-steps">
          <li>Name one phone <strong>Festival HQ</strong> and keep its internet on.</li>
          <li>Open AirPing on both phones and keep it on screen. Festival HQ connects to the other phone by itself.</li>
          <li>On the other phone, hold <strong>SOS</strong> for two seconds.</li>
          <li>Press <strong>Send help</strong> on the dashboard and watch the phone follow.</li>
        </ol>
        <p className="pitch-access-links">
          <Link href="/#try">No phones at hand? Try the SOS loop in your browser<ArrowRight size={15} aria-hidden="true" /></Link>
          <Link href="/">Back to AirPing</Link>
        </p>
      </div>
    </main>
  );
}
