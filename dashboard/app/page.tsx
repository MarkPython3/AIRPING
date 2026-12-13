import { statSync } from "node:fs";
import { join } from "node:path";
import type { Metadata } from "next";
import Pitch from "@/components/pitch/Pitch";
import { androidDownloadUrl } from "@/lib/download";

export const metadata: Metadata = {
  title: { absolute: "AirPing · No signal. Still connected." },
  description: "Offline mesh chat and SOS for festivals. Phones relay messages to each other over Bluetooth and Wi-Fi, and an SOS reaches the organizers with zero bars.",
};

/** Read once at build time, so the button states the real size of the APK we ship. */
function apkSize(): string {
  try {
    const bytes = statSync(join(process.cwd(), "public", "airping.apk")).size;
    return `${(bytes / 1_000_000).toFixed(1)} MB`;
  } catch {
    return "15 MB";
  }
}

export default function Home() {
  return <Pitch downloadUrl={androidDownloadUrl()} apkSize={apkSize()} />;
}
