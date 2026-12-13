import Link from "next/link";
import Brand from "@/components/pitch/Brand";
import { mono, sans } from "@/components/pitch/fonts";
import { androidDownloadUrl } from "@/lib/download";
import "@/components/pitch/pitch.css";

export const metadata = { title: { absolute: "Download for Android · AirPing" } };
export default function Download() {
  const url = androidDownloadUrl() ?? "/airping.apk";
  return <main className={`pitch pitch-access ${sans.variable} ${mono.variable}`}><Link href="/" aria-label="AirPing home"><Brand /></Link><div className="pitch-access-content"><span className="pitch-eyebrow">AIRPING / ANDROID</span><h1>{url ? "Take the network with you." : "The next connection is coming."}</h1><p>{url ? "Download the Android release. Nearby-device permissions are required for mesh connectivity; delivery depends on available peers." : "A public Android APK has not been published yet. The download will appear here when an audited release is available."}</p>{url && <a className="pitch-button pitch-button-primary" href={url}>Download for Android ↗</a>}<p><Link className="pitch-button" href="/#connected">Back to AirPing</Link></p></div></main>;
}
