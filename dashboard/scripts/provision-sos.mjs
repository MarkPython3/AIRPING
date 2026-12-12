import { generateKeyPairSync, randomBytes } from "node:crypto";
import { mkdirSync, readFileSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { spawnSync } from "node:child_process";

const [gatewayId, output = ".airping/demo"] = process.argv.slice(2);
if (!gatewayId || !/^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/.test(gatewayId)) {
  process.stderr.write("Usage: node scripts/provision-sos.mjs <gateway-device-uuid> [output-directory]\n");
  process.exitCode = 1;
} else {
  const dir = resolve(output);
  process.umask(0o077);
  mkdirSync(dirname(dir), { recursive: true, mode: 0o700 });
  mkdirSync(dir, { mode: 0o700 });
  const result = spawnSync("openssl", [
    "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-sha256", "-days", "7",
    "-subj", "/CN=localhost", "-addext", "subjectAltName=DNS:localhost,IP:127.0.0.1",
    "-keyout", "tls-key.pem", "-out", "tls-cert.pem",
  ], { cwd: dir, stdio: "ignore" });
  if (result.status !== 0) throw new Error("OpenSSL could not create the local TLS certificate");
  const pair = () => generateKeyPairSync("rsa", {
    modulusLength: 3072,
    publicKeyEncoding: { type: "spki", format: "der" },
    privateKeyEncoding: { type: "pkcs8", format: "der" },
  });
  const encrypt = pair();
  const sign = pair();
  const authority = pair();
  const publicFile = {
    version: 1, gatewayId, encryptionPublic: encrypt.publicKey.toString("base64url"),
    signingPublic: sign.publicKey.toString("base64url"),
    backendSigningPublic: authority.publicKey.toString("base64url"),
  };
  const secret = () => randomBytes(32).toString("base64url");
  const token = secret();
  const organizer = secret();
  function save(name, value) {
    writeFileSync(resolve(dir, name), value + "\n", { mode: 0o600, flag: "wx" });
  }
  save("participant.json", JSON.stringify(publicFile));
  save("gateway.json", JSON.stringify({
    ...publicFile, encryptionPrivate: encrypt.privateKey.toString("base64url"),
    signingPrivate: sign.privateKey.toString("base64url"), backendUrl: "https://127.0.0.1:3443",
    backendToken: token, certificatePem: readFileSync(resolve(dir, "tls-cert.pem"), "utf8"),
  }));
  save("organizer.txt", organizer);
  save("backend.env", [
    "AIRPING_ORGANIZER_SECRET=" + organizer,
    "AIRPING_SOS_SIGNING_KEY=" + authority.privateKey.toString("base64url"),
    "AIRPING_GATEWAY_TOKENS=" + JSON.stringify({ [gatewayId]: token }),
    "AIRPING_DASHBOARD_ORIGIN=https://localhost:3443",
    "AIRPING_SOS_DB=" + resolve(dir, "sos.sqlite"),
  ].join("\n"));
  process.stdout.write("Wrote local SOS provisioning files to " + dir + "\n");
}
