import { spawn } from "node:child_process";
import { delimiter, dirname, resolve } from "node:path";
import { loadEnvFile } from "node:process";
import { fileURLToPath } from "node:url";

const dashboard = fileURLToPath(new URL("../", import.meta.url));
const dir = resolve(dashboard, process.argv[2] ?? ".airping/demo");
loadEnvFile(resolve(dir, "backend.env"));
const env = {
  ...process.env,
  PATH: dirname(process.execPath) + delimiter + (process.env.PATH ?? ""),
  NEXT_TELEMETRY_DISABLED: "1",
};
const server = spawn(process.execPath, [
  resolve(dashboard, "node_modules/next/dist/bin/next"), "dev",
  "--webpack", "--hostname", "127.0.0.1", "--port", "3443", "--experimental-https",
  "--experimental-https-key", resolve(dir, "tls-key.pem"),
  "--experimental-https-cert", resolve(dir, "tls-cert.pem"),
], { cwd: dashboard, stdio: "inherit", env });
server.on("error", (error) => { throw error; });
server.on("exit", (code) => { process.exitCode = code ?? 1; });
for (const signal of ["SIGINT", "SIGTERM"]) {
  process.on(signal, () => server.kill(signal));
}
