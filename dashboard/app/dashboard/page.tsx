"use client";
// ⚠️ FIȘIER COMUN — doar asamblează componentele. Schimbați layout-ul după ce vorbiți.

import dynamic from "next/dynamic";
import Header from "@/components/layout/Header";
import StatsBar from "@/components/stats/StatsBar";
import SosFeed from "@/components/sos/SosFeed";
import SosDetail from "@/components/sos/SosDetail";
import { useDashboardData } from "@/lib/useDashboardData";

// Leaflet nu merge pe server → încărcăm harta doar în browser.
const Map = dynamic(() => import("@/components/map/Map"), {
  ssr: false,
  loading: () => <div className="flex h-full items-center justify-center text-white/40">Se încarcă harta…</div>,
});

export default function DashboardPage() {
  const { people, sosList, selectedSos, setSelectedSosId, resolveSos } = useDashboardData();

  return (
    <div className="flex h-screen flex-col">
      <Header />
      <StatsBar people={people} sosList={sosList} />
      <div className="flex min-h-0 flex-1 flex-col md:flex-row">
        <main className="min-h-[300px] flex-1">
          <Map people={people} selectedSos={selectedSos} />
        </main>
        <aside className="flex w-full flex-col border-l border-white/10 md:w-96">
          <div className="min-h-0 flex-1">
            <SosFeed sosList={sosList} selectedId={selectedSos?.id ?? null} onSelect={setSelectedSosId} />
          </div>
          <div className="border-t border-white/10">
            <SosDetail sos={selectedSos} onResolve={resolveSos} />
          </div>
        </aside>
      </div>
    </div>
  );
}
