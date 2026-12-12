"use client";
// ⚠️ FIȘIER COMUN — doar asamblează componentele. Schimbați layout-ul după ce vorbiți.

import { useState } from "react";
import { useSos } from "@/components/sos/useSos";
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
  const { people } = useDashboardData();
  const sos = useSos();
  const [selectedId, setSelectedId] = useState<string | null>(null);
  const selectedSos = sos.incidents.find((item) => item.id === selectedId) ?? null;

  return (
    <div className="flex min-h-screen flex-col md:h-screen">
      <Header />
      <StatsBar people={people} sosList={sos.incidents} />
      <div className="flex min-h-0 flex-1 flex-col md:flex-row">
        <main className="min-h-[300px] flex-1">
          <Map people={people} selectedSos={selectedSos} />
        </main>
        <aside className="flex min-h-[22rem] max-h-[85vh] w-full flex-col border-l border-white/10 md:max-h-none md:w-96">
          <div className="min-h-0 flex-1">
            <SosFeed sos={sos} selectedId={selectedSos?.id ?? null} onSelect={setSelectedId} />
          </div>
          {selectedSos && (
            <div className="border-t border-white/10">
              <SosDetail sos={selectedSos} enabled={sos.connection === "live" && !sos.busy}
                onAction={sos.action} onClose={() => setSelectedId(null)} />
            </div>
          )}
        </aside>
      </div>
    </div>
  );
}
