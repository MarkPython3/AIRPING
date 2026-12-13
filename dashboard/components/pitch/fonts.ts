import localFont from "next/font/local";

// Self-hosted so the build never needs the network, and every juror's laptop renders the
// same face instead of falling back to DejaVu or Segoe.
export const sans = localFont({
  src: "./fonts/Geist-Variable.woff2",
  variable: "--font-sans",
  weight: "100 900",
  display: "swap",
  fallback: ["Inter", "SF Pro Display", "system-ui", "Segoe UI", "Roboto", "Helvetica Neue", "Arial", "sans-serif"],
});

export const mono = localFont({
  src: "./fonts/GeistMono-Variable.woff2",
  variable: "--font-mono",
  weight: "100 900",
  display: "swap",
  fallback: ["SF Mono", "ui-monospace", "Menlo", "Consolas", "monospace"],
});
