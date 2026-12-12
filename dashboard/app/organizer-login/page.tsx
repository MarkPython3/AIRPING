import { headers } from "next/headers";
import Link from "next/link";
import Brand from "@/components/pitch/Brand";
import "@/components/pitch/pitch.css";

export const metadata = { title: "Organizer access — AIRPING" };
export default async function OrganizerAccess() {
  const host = (await headers()).get("host")?.replace(/:\d+$/, "");
  const local = ["localhost", "127.0.0.1", "[::1]"].includes(host ?? "");
  return <main className="pitch pitch-access"><Link href="/" aria-label="AirPing home"><Brand /></Link><div className="pitch-access-content"><span className="pitch-eyebrow">AIRPING / ORGANIZER ACCESS</span><h1>Your side of the crowd.</h1><p>The current organizer console runs locally on the event computer. Account sign-in is not implemented in this version.</p>{local ? <><p>You are on the local console host. Open the dashboard for the live demonstration.</p><Link className="pitch-button pitch-button-primary" href="/dashboard">Open local organizer console ↗</Link><small>Local access only. This is not an authenticated account session.</small></> : <p>Open the console on the event computer. Remote organizer access is unavailable until authentication is implemented.</p>}<Link className="pitch-button" href="/#connected">Back to AIRPING</Link></div></main>;
}
