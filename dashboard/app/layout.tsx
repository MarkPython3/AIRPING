// 👤 PERSOANA 3 — layout-ul general (font, temă, metadata)
import type { Metadata, Viewport } from "next";
import "./globals.css";

export const metadata: Metadata = {
  title: "AIRPING — Festival Command Center",
  description: "Live crowd monitoring dashboard for festival organizers",
};

export const viewport: Viewport = {
  themeColor: "#000000",
};

// Dark by default. A saved light choice is applied before the first paint, so there is no flash.
const themeScript = `try{if(localStorage.getItem("airping-theme")==="light")document.documentElement.dataset.theme="light"}catch(e){}`;

export default function RootLayout({ children }: { children: React.ReactNode }) {
  return (
    <html lang="en" data-theme="dark" suppressHydrationWarning>
      <head>
        <script dangerouslySetInnerHTML={{ __html: themeScript }} />
      </head>
      <body className="antialiased">{children}</body>
    </html>
  );
}
