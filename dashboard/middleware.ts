import { NextResponse, type NextRequest } from "next/server";

/** Retain the existing loopback console policy, including the legacy standalone console. */
export function middleware(request: NextRequest) {
  const host = request.headers.get("host")?.replace(/:\d+$/, "");
  if (!["localhost", "127.0.0.1", "[::1]"].includes(host ?? "")) {
    return NextResponse.redirect(new URL("/organizer-login", request.url));
  }
  return NextResponse.next();
}
export const config = { matcher: ["/dashboard/:path*", "/sos-live.html"] };
