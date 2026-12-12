import { headers } from "next/headers";
import { redirect } from "next/navigation";
import DashboardClient from "./DashboardClient";

// Match the existing local-console API policy; never mount operational UI on a public host.
export default async function DashboardPage() {
  const host = (await headers()).get("host")?.replace(/:\d+$/, "");
  if (!["localhost", "127.0.0.1", "[::1]"].includes(host ?? "")) redirect("/organizer-login");
  return <DashboardClient />;
}
