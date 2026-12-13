// Visual + functional check of the website with a real Chrome (puppeteer-core).
//   node scripts/shoot.mjs [baseUrl] [outDir]
// Screenshots the pitch at several scroll positions (desktop + phone), the dashboard,
// and fails loudly on console errors, page errors and broken links/buttons.
import { createRequire } from "node:module";
import { mkdirSync, writeFileSync, existsSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";

const require = createRequire(import.meta.url);
const globalRoot = join(process.execPath, "../../lib/node_modules");
const puppeteer = require(existsSync(join(globalRoot, "puppeteer-core")) ? join(globalRoot, "puppeteer-core") : "puppeteer-core");

const base = (process.argv[2] ?? "http://localhost:3000").replace(/\/$/, "");
const out = process.argv[3] ?? "shots";
mkdirSync(out, { recursive: true });
const chrome = process.env.CHROME ?? join(homedir(), ".cache/puppeteer/chrome/linux-157.0.8103.38/chrome-linux64/chrome");

const browser = await puppeteer.launch({ executablePath: chrome, headless: true, args: ["--no-sandbox", "--autoplay-policy=no-user-gesture-required"] });
const report = { base, problems: [], shots: [] };
const IGNORE = [/api\/sos/, /favicon/, /Download the React DevTools/, /\[HMR\]/, /\[Fast Refresh\]/];

async function open(path, viewport) {
  const page = await browser.newPage();
  await page.setViewport(viewport);
  page.on("console", (m) => {
    if (m.type() === "error" && !IGNORE.some((r) => r.test(m.text()))) report.problems.push(`${path} console: ${m.text().slice(0, 300)}`);
  });
  page.on("pageerror", (e) => report.problems.push(`${path} pageerror: ${String(e).slice(0, 300)}`));
  // A loop unmounted as the page scrolls past its scene cancels its own download: not a fault.
  page.on("requestfailed", (r) => { if (/\.mp4$/.test(r.url()) && r.failure()?.errorText === "net::ERR_ABORTED") return; if (!IGNORE.some((x) => x.test(r.url()))) report.problems.push(`${path} requestfailed: ${r.url()} ${r.failure()?.errorText}`); });
  page.on("response", (r) => { if (r.status() >= 400 && !IGNORE.some((x) => x.test(r.url()))) report.problems.push(`${path} HTTP ${r.status()}: ${r.url()}`); });
  // Never touch the live demo topic: ntfy is answered locally (an empty event stream, and
  // any POST is swallowed). The pitch "/" must not even try.
  await page.setRequestInterception(true);
  page.on("request", (r) => {
    if (!/ntfy\.sh/.test(r.url())) return r.continue();
    if (path === "/") report.problems.push(`/ requested ntfy: ${r.method()} ${r.url()}`);
    if (r.method() !== "GET") return r.respond({ status: 200, contentType: "application/json", body: "{}" });
    return r.respond({ status: 200, contentType: "text/event-stream", headers: { "Access-Control-Allow-Origin": "*" }, body: ": local stub\n\n" });
  });
  await page.goto(base + path, { waitUntil: "networkidle2", timeout: 90_000 }).catch((e) => report.problems.push(`${path} goto: ${e.message}`));
  return page;
}

async function shot(page, name) {
  const file = join(out, name + ".png");
  await page.screenshot({ path: file });
  report.shots.push(file);
}

const views = { desktop: { width: 1440, height: 900 }, phone: { width: 390, height: 844, isMobile: true, hasTouch: true, deviceScaleFactor: 2 } };
// The pitch is also checked on a small phone, a large phone and a phone held sideways.
const pitchViews = {
  ...views,
  phone360: { width: 360, height: 740, isMobile: true, hasTouch: true, deviceScaleFactor: 2 },
  phone430: { width: 430, height: 932, isMobile: true, hasTouch: true, deviceScaleFactor: 2 },
  landscape: { width: 844, height: 390, isMobile: true, hasTouch: true, deviceScaleFactor: 2 },
};

for (const [label, viewport] of Object.entries(pitchViews)) {
  const page = await open("/", viewport);
  await new Promise((r) => setTimeout(r, 1500));
  const total = await page.evaluate(() => document.documentElement.scrollHeight - innerHeight);
  const stops = 12;
  for (let i = 0; i <= stops; i++) {
    await page.evaluate((y) => scrollTo(0, y), Math.round((total * i) / stops));
    await new Promise((r) => setTimeout(r, 900));
    await shot(page, `pitch-${label}-${String(i).padStart(2, "0")}`);
  }
  // The two calls to action at the end must exist and point somewhere real.
  const links = await page.evaluate(() => [...document.querySelectorAll("a")].map((a) => ({ text: a.textContent.trim(), href: a.getAttribute("href") })));
  for (const want of [/apk/i, /dashboard/i]) {
    if (!links.some((l) => want.test(l.text + " " + l.href))) report.problems.push(`pitch-${label}: no link matching ${want}`);
  }
  report[`links-${label}`] = links.filter((l) => l.href && !l.href.startsWith("#"));
  await page.close();
}

for (const [label, viewport] of Object.entries(views)) {
  const page = await open("/dashboard", viewport);
  await new Promise((r) => setTimeout(r, 6000));
  await shot(page, `dashboard-${label}`);
  report[`dashboard-${label}-text`] = await page.evaluate(() => document.body.innerText.slice(0, 600));
  await page.close();
}

// Every same-site link must resolve.
const seen = new Set();
for (const l of [...(report["links-desktop"] ?? []), ...(report["links-phone"] ?? [])]) {
  if (!l.href.startsWith("/") || seen.has(l.href)) continue;
  seen.add(l.href);
  const res = await fetch(base + l.href, { method: "HEAD", redirect: "follow" }).catch((e) => ({ status: "ERR " + e.message }));
  if (!(res.status >= 200 && res.status < 400)) report.problems.push(`link ${l.href} -> ${res.status}`);
}

await browser.close();
writeFileSync(join(out, "report.json"), JSON.stringify(report, null, 2));
console.log(JSON.stringify({ problems: report.problems, shots: report.shots.length }, null, 2));
process.exit(report.problems.length ? 1 : 0);
