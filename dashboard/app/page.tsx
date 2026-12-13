import type { Metadata } from "next";
import Pitch from "@/components/pitch/Pitch";
import { androidDownloadUrl, apkSize } from "@/lib/download";

export const metadata: Metadata = {
  title: { absolute: "AirPing · No signal. Still connected." },
  description: "Offline mesh chat and SOS for festivals. Phones relay messages to each other over Bluetooth and Wi-Fi, and an SOS reaches the organizers with zero bars.",
};

export default function Home() {
  return <Pitch downloadUrl={androidDownloadUrl()} apkSize={apkSize()} />;
}
