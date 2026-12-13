import type { Metadata } from "next";
import DashboardClient from "./DashboardClient";

export const metadata: Metadata = {
  title: "Festival HQ · AirPing",
  description: "Organizer console: SOS alerts from the phones, relayed by Festival HQ, over a simulated crowd map.",
};

// Demo: the dashboard is open to everyone, no sign-in.
export default function DashboardPage() {
  return <DashboardClient />;
}
