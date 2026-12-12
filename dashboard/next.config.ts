import type { NextConfig } from "next";

const nextConfig: NextConfig = {
  logging: { incomingRequests: { ignore: [/^\/api\/sos(?:\/|$)/] } },
  // Hide the Next.js corner badge during development; it covers the dashboard.
  devIndicators: false,
};

export default nextConfig;
