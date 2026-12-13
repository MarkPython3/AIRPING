// 👤 PERSOANA 3 — layout-ul general (font, temă, metadata)
import type { Metadata, Viewport } from "next";
import { mono, sans } from "@/components/pitch/fonts";
import "./globals.css";

const description = "Offline mesh chat and SOS for festivals. Phones relay messages to each other over Bluetooth and Wi-Fi, and an SOS reaches the organizers with zero bars.";

export const metadata: Metadata = {
  metadataBase: new URL("https://airping1.vercel.app"),
  title: "AirPing · No signal. Still connected.",
  description,
  applicationName: "AirPing",
  openGraph: {
    type: "website",
    siteName: "AirPing",
    url: "/",
    title: "AirPing · No signal. Still connected.",
    description,
    images: [{ url: "/og.png", width: 1200, height: 630, alt: "AirPing. No signal. Still connected." }],
  },
  twitter: {
    card: "summary_large_image",
    title: "AirPing · No signal. Still connected.",
    description,
    images: ["/og.png"],
  },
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
      <body className={`${sans.variable} ${mono.variable} antialiased`}>{children}</body>
    </html>
  );
}
