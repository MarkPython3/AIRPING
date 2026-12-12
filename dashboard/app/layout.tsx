// 👤 PERSOANA 3 — layout-ul general (font, temă, metadata)
import type { Metadata } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "AIRPING — Dashboard urgențe",
  description: "Dashboard live cu oameni pe hartă și cereri SOS (Hackstage)",
};

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="ro">
      <body className="antialiased">{children}</body>
    </html>
  );
}
