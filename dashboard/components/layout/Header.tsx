// 👤 PERSOANA 3 — HEADER
//
// TODO (Persoana 3):
//  - logo AIRPING
//  - ceas live / indicator "LIVE"
//  - link spre hero page

export default function Header() {
  return (
    <header className="flex items-center justify-between border-b border-white/10 px-4 py-3">
      <div className="flex items-center gap-2">
        <span className="h-3 w-3 animate-pulse rounded-full bg-red-500" />
        <h1 className="text-lg font-bold tracking-wide">AIRPING</h1>
        <span className="text-sm text-white/40">Dashboard urgențe</span>
      </div>
      <span className="text-xs text-white/40">Hackstage 2026</span>
    </header>
  );
}
