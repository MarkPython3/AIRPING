// Production server for the presentation: same address and certificate as run-sos-dev.mjs
// (https://127.0.0.1:3443, so the gateway phone works unchanged), but with the optimised
// build, which runs the map more smoothly than the dev server.
// Usage: node scripts/run-sos-demo.mjs [dir]   (dir defaults to .airping/demo)
// It builds first when the sources changed since the last build.
import { spawnSync } from "node:child_process";
import { readdirSync, readFileSync, statSync } from "node:fs";
import { createServer } from "node:https";
import { join, resolve } from "node:path";
import { loadEnvFile } from "node:process";
import { fileURLToPath } from "node:url";

const dashboard = fileURLToPath(new URL("../", import.meta.url));
const dir = resolve(dashboard, process.argv[2] ?? ".airping/demo");
loadEnvFile(resolve(dir, "backend.env"));
process.env.NEXT_TELEMETRY_DISABLED = "1";

function newest(path) {
  const info = statSync(path);
  if (!info.isDirectory()) return info.mtimeMs;
  return Math.max(0, ...readdirSync(path).map((name) => newest(join(path, name))));
}

const built = (() => {
  try {
    return statSync(resolve(dashboard, ".next/BUILD_ID")).mtimeMs;
  } catch {
    return 0;
  }
})();
const sources = Math.max(
  ...["app", "components", "lib", "public", "next.config.ts", "package.json"].map((p) => newest(resolve(dashboard, p))),
);
if (sources > built) {
  console.log("Building the dashboard…");
  const build = spawnSync(process.execPath, [resolve(dashboard, "node_modules/next/dist/bin/next"), "build"], {
    cwd: dashboard,
    stdio: "inherit",
    env: process.env,
  });
  if (build.status !== 0) process.exit(build.status ?? 1);
}

const { default: next } = await import("next");
const app = next({ dev: false, dir: dashboard, hostname: "127.0.0.1", port: 3443 });
await app.prepare();
const handle = app.getRequestHandler();
createServer(
  { key: readFileSync(resolve(dir, "tls-key.pem")), cert: readFileSync(resolve(dir, "tls-cert.pem")) },
  (req, res) => handle(req, res),
).listen(3443, "127.0.0.1", () => {
  console.log("AirPing dashboard: https://localhost:3443/dashboard");
});
