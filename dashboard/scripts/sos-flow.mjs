// End-to-end check of the organizer console's SOS flow, in a real Chrome, with a FAKE relay.
//   node scripts/sos-flow.mjs [baseUrl] [outDir]
//
// Every request to ntfy.sh is intercepted and answered here; none ever reaches the network,
// so nothing is published to the real topic. The fake relay:
//   - answers GET …/sse with an SSE body holding the events the page has not seen yet
//     (by Last-Event-ID, like ntfy) and asks the browser to reconnect quickly (retry: 250),
//     which gives a live stream;
//   - captures POSTs (Send help, Mark resolved, Reset demo) and feeds them back into the
//     stream, so the round trip renders exactly as in production.
// Steps: all clear → SOS arrives → Send help → Help on the way → Mark resolved → a second SOS
// stopped from the phone → Reset demo. Screenshots at 1440x900 and 390x844 (plus a light-theme
// pass and a 1280x720 button-visibility check). Exits 1 on any failed check or console error.
import { createRequire } from "node:module";
import { existsSync, mkdirSync, writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";

const require = createRequire(import.meta.url);
const globalRoot = join(process.execPath, "../../lib/node_modules");
const puppeteer = require(existsSync(join(globalRoot, "puppeteer-core")) ? join(globalRoot, "puppeteer-core") : "puppeteer-core");

const base = (process.argv[2] ?? "http://localhost:3000").replace(/\/$/, "");
const out = process.argv[3] ?? "shots/sos-flow";
mkdirSync(out, { recursive: true });
const chrome = process.env.CHROME ?? join(homedir(), ".cache/puppeteer/chrome/linux-157.0.8103.38/chrome-linux64/chrome");
const TOPIC = "airping-hackstage-demo-k7q2";
const IGNORE = [/Download the React DevTools/, /\[HMR\]/, /\[Fast Refresh\]/, /favicon/,
  // In HOSTED mode the 403 from the simulated Vercel server is expected.
  ...(process.env.HOSTED === "1" ? [/status of 403/] : [])];

const browser = await puppeteer.launch({
  executablePath: chrome,
  headless: true,
  args: ["--no-sandbox", "--autoplay-policy=no-user-gesture-required"],
});
const report = { base, problems: [], checks: [], shots: [], posts: [], leaks: [] };
const sleep = (ms) => new Promise((r) => setTimeout(r, ms));
function check(ok, what) {
  report.checks.push(`${ok ? "ok  " : "FAIL"} ${what}`);
  if (!ok) report.problems.push(what);
  return ok;
}

/** A fake ntfy topic for one page. */
function fakeRelay(page, label) {
  const events = []; // { id, time, message }
  const posts = [];
  let next = 1;
  let holdEcho = 0; // ms to wait before a POST shows up in the stream (to see "Sending…")
  const cors = { "Access-Control-Allow-Origin": "*", "Access-Control-Allow-Headers": "*", "Access-Control-Allow-Methods": "GET, POST, PUT, OPTIONS" };
  const publish = (event) => {
    const id = `fake${String(next++).padStart(4, "0")}`;
    events.push({ id, time: Math.floor(Date.now() / 1000), message: JSON.stringify(event) });
  };
  page.on("request", (req) => {
    let host = "";
    try {
      host = new URL(req.url()).hostname;
    } catch {
      // data: and similar
    }
    // HOSTED=1 makes the local SOS server answer like it does on Vercel (403), so the console
    // has to run on the mesh feed alone.
    if (process.env.HOSTED === "1" && /\/api\/sos(\/|$|\?)/.test(req.url())) {
      return void req.respond({ status: 403, contentType: "application/json", body: '{"error":"local only"}' });
    }
    if (host !== "ntfy.sh" && !host.endsWith(".ntfy.sh")) return void req.continue();
    // From here on the request is answered locally. It is never continued to the network.
    const url = new URL(req.url());
    const method = req.method();
    if (method === "OPTIONS") return void req.respond({ status: 204, headers: cors, body: "" });
    if (method === "GET" && url.pathname === `/${TOPIC}/sse`) {
      const after = req.headers()["last-event-id"];
      const from = after ? events.findIndex((e) => e.id === after) + 1 : 0;
      let body = "retry: 250\n\n";
      body += `event: open\ndata: ${JSON.stringify({ id: "open", time: Math.floor(Date.now() / 1000), event: "open", topic: TOPIC })}\n\n`;
      for (const e of events.slice(Math.max(0, from))) {
        body += `id: ${e.id}\ndata: ${JSON.stringify({ id: e.id, time: e.time, event: "message", topic: TOPIC, message: e.message })}\n\n`;
      }
      return void req.respond({ status: 200, headers: { ...cors, "Content-Type": "text/event-stream", "Cache-Control": "no-cache" }, body });
    }
    if ((method === "POST" || method === "PUT") && url.pathname === `/${TOPIC}`) {
      let parsed = null;
      try {
        parsed = JSON.parse(req.postData() ?? "");
      } catch {
        // recorded as null: a check will fail
      }
      posts.push(parsed);
      report.posts.push({ label, body: parsed });
      setTimeout(() => parsed && publish(parsed), holdEcho);
      return void req.respond({
        status: 200,
        headers: { ...cors, "Content-Type": "application/json" },
        body: JSON.stringify({ id: "posted", time: Math.floor(Date.now() / 1000), event: "message", topic: TOPIC }),
      });
    }
    report.leaks.push(`${label}: unexpected ${method} ${req.url()} (answered 404 locally)`);
    return void req.respond({ status: 404, headers: cors, body: "" });
  });
  return {
    publish,
    posts,
    hold(ms) {
      holdEcho = ms;
    },
  };
}

async function open(label, viewport, { theme = "dark" } = {}) {
  const context = await browser.createBrowserContext();
  const page = await context.newPage();
  await page.setViewport(viewport);
  await page.setRequestInterception(true);
  const relay = fakeRelay(page, label);
  await page.evaluateOnNewDocument((t) => {
    try {
      localStorage.setItem("airping-theme", t);
    } catch {}
  }, theme);
  page.on("console", (m) => {
    if (m.type() === "error" && !IGNORE.some((r) => r.test(m.text()))) report.problems.push(`${label} console: ${m.text().slice(0, 300)}`);
  });
  page.on("pageerror", (e) => report.problems.push(`${label} pageerror: ${String(e).slice(0, 300)}`));
  page.on("dialog", (d) => d.accept());
  await page.goto(`${base}/dashboard`, { waitUntil: "domcontentloaded", timeout: 90_000 });
  await page.waitForSelector('[data-testid="relay"][data-state="live"]', { timeout: 30_000 });
  await page.waitForSelector('[data-testid="all-clear"]', { timeout: 15_000 });
  await sleep(2500); // map tiles, crowd, and the relay's "history is in" moment (1.5 s)
  return { page, context, relay };
}

async function shot(page, name) {
  const file = join(out, `${name}.png`);
  await page.screenshot({ path: file });
  report.shots.push(file);
}

const text = (page, selector) => page.$eval(selector, (el) => el.textContent ?? "").catch(() => "");
const doneSteps = (page) => page.$$eval('[data-testid="incident-card"] li[data-done]', (els) => els.length).catch(() => -1);

async function inView(page, selector, what) {
  const box = await page.$eval(selector, (el) => {
    const r = el.getBoundingClientRect();
    return { top: r.top, bottom: r.bottom, left: r.left, right: r.right, w: innerWidth, h: innerHeight };
  }).catch(() => null);
  return check(!!box && box.top >= 0 && box.left >= 0 && box.bottom <= box.h && box.right <= box.w, `${what} fully inside the viewport ${box ? JSON.stringify(box) : "(missing)"}`);
}

async function flow(label, viewport, { theme = "dark", full = true } = {}) {
  const phone = viewport.width < 1024;
  const { page, context, relay } = await open(label, viewport, { theme });
  const actionScope = phone ? '[data-testid="phone-bar"]' : '[data-testid="incident-card"]';

  check((await text(page, '[data-testid="all-clear"]')).includes("All clear"), `${label}: empty state says All clear`);
  check((await page.$$('[data-testid="simulated-badge"]')).length >= 1, `${label}: a "Simulated crowd" badge is on screen`);
  // A click anywhere arms the alert sound (browsers need a gesture).
  await page.click("h1");
  await sleep(300);
  if (!phone) check((await text(page, '[data-testid="sound"]')).includes("Sound on"), `${label}: first click arms the sound`);
  await shot(page, `${label}-01-all-clear`);

  // ── An SOS arrives from the mesh ──
  const at = Date.now() - 3000; // pressed on the phone a few seconds ago, then hopped here
  const fromId = "a7c2e9f0-3b1d-4e5a-9c8b-2f6d1e0a4b7c";
  relay.publish({ kind: "sos", name: "Ana Popescu", category: "Medical", battery: "42%", fromId, at });
  await page.waitForSelector('[data-testid="incident-card"][data-status="BACKEND_RECEIVED"]', { timeout: 10_000 });
  await sleep(700);
  await shot(page, `${label}-02-arrival`);
  const titles = [await page.title()];
  await sleep(1100); // the title blinks once a second
  titles.push(await page.title());
  check(titles.some((t) => t.includes("SOS")), `${label}: tab title calls for attention (${titles.join(" / ")})`);
  check((await text(page, '[data-testid="alert-banner"]')).includes("Ana Popescu"), `${label}: red banner names the person`);
  check((await page.$('[data-testid="alert-banner"][data-tone="loud"]')) !== null, `${label}: banner is in its loud state`);
  check((await doneSteps(page)) === 2, `${label}: stepper shows Sent + Organizers have it`);
  check((await text(page, '[data-testid="open-count"]')).includes("1") || phone, `${label}: header counts 1 open SOS`);
  await sleep(1800); // map flight and route drawing settle
  await shot(page, `${label}-03-incident`);
  const sendHelp = `${actionScope} [data-action="IN_PROGRESS"]`;
  check((await text(page, sendHelp)).includes("Send help"), `${label}: the one primary action is Send help`);
  await inView(page, sendHelp, `${label}: Send help button`);

  // ── Send help ──
  relay.hold(1200); // let the "Sending to Festival HQ…" state show before the echo arrives
  await page.click(sendHelp);
  await sleep(450);
  await shot(page, `${label}-04-sending`);
  check((await text(page, actionScope)).includes("Sending to Festival HQ"), `${label}: button waits for the relay's echo`);
  const help = relay.posts.at(-1);
  check(help?.kind === "update" && help.status === "IN_PROGRESS" && help.fromId === fromId && help.alertAt === at && typeof help.at === "number",
    `${label}: Send help posted ${JSON.stringify(help)}`);
  await page.waitForSelector('[data-testid="incident-card"][data-status="IN_PROGRESS"]', { timeout: 10_000 });
  relay.hold(0);
  await sleep(600);
  check((await doneSteps(page)) === 3, `${label}: stepper lights Help on the way`);
  check((await page.$('[data-testid="alert-banner"][data-tone="calm"]')) !== null, `${label}: banner calms to a thin strip`);
  const resolve = `${actionScope} [data-action="RESOLVED"]`;
  check((await text(page, resolve)).includes("Mark resolved"), `${label}: next action is Mark resolved`);
  await sleep(3500); // the simulated medic team walks the route
  await shot(page, `${label}-05-help-on-the-way`);

  // ── Mark resolved ──
  await page.click(resolve);
  await page.waitForSelector('[data-testid="incident-card"][data-status="RESOLVED"]', { timeout: 10_000 });
  const done = relay.posts.at(-1);
  check(done?.kind === "update" && done.status === "RESOLVED" && done.fromId === fromId && done.alertAt === at,
    `${label}: Mark resolved posted ${JSON.stringify(done)}`);
  await sleep(900);
  check((await doneSteps(page)) === 4, `${label}: all four steps lit`);
  check((await page.$('[data-testid="alert-banner"]')) === null, `${label}: banner gone once resolved`);
  check(!(await page.title()).includes("SOS"), `${label}: tab title back to normal`);
  check((await page.$('[data-testid="phone-bar"]')) === null, `${label}: no action bar once resolved`);
  await shot(page, `${label}-06-resolved`);

  if (full) {
    // ── A second person sends an SOS and stops it from the phone ──
    const other = "5e1b7d20-9f3a-4c6e-8d2b-7a0c4f9e1d33";
    const at2 = Date.now() - 2000;
    relay.publish({ kind: "sos", name: "Mihai", category: "Security", battery: "77%", fromId: other, at: at2 });
    await page.waitForFunction(() => document.querySelector('[data-testid="alert-banner"]')?.textContent?.includes("Mihai"), { timeout: 10_000 });
    await sleep(1500);
    relay.publish({ kind: "stop", name: "Mihai", fromId: other, at: Date.now() });
    await page.waitForSelector('[data-testid="incident-card"][data-status="CANCELLED"]', { timeout: 10_000 });
    await sleep(800);
    check((await text(page, '[data-testid="incident-card"]')).includes("Stopped by Mihai"), `${label}: a stopped SOS says who stopped it`);
    check(!relay.posts.some((p) => p?.fromId === other), `${label}: nothing posted for the stopped SOS`);
    await shot(page, `${label}-07-stopped`);

    // ── Reset demo ──
    await page.keyboard.press("Escape"); // close the card
    await sleep(300);
    await page.click('[aria-label="Incident options"]');
    await sleep(300);
    await shot(page, `${label}-08-menu`);
    const reset = await page.$$("button");
    for (const b of reset) {
      if ((await b.evaluate((el) => el.textContent ?? "")).includes("Reset demo")) {
        await b.click();
        break;
      }
    }
    await page.waitForFunction(() => document.querySelectorAll('[data-testid="incident-tile"]').length === 0, { timeout: 10_000 }).catch(() => {});
    const clear = relay.posts.at(-1);
    check(clear?.kind === "clear" && typeof clear.at === "number", `${label}: Reset demo posted ${JSON.stringify(clear)}`);
    check((await page.$$('[data-testid="incident-tile"]')).length === 0, `${label}: reset empties the list`);
    await sleep(600);
    await shot(page, `${label}-09-reset`);
  }

  await page.close();
  await context.close();
}

const desktop = { width: 1440, height: 900 };
const phone = { width: 390, height: 844, isMobile: true, hasTouch: true, deviceScaleFactor: 2 };

try {
  await flow("desktop", desktop);
  await flow("phone", phone);
  await flow("light", desktop, { theme: "light", full: false });
  // Projector size: the primary action must be fully visible without scrolling.
  {
    const { page, context, relay } = await open("1280", { width: 1280, height: 720 });
    relay.publish({ kind: "sos", name: "Ana Popescu", category: "Medical", battery: "42%", fromId: "x-1280", at: Date.now() - 2000 });
    await page.waitForSelector('[data-testid="incident-card"][data-status="BACKEND_RECEIVED"]', { timeout: 10_000 });
    await sleep(2200);
    await inView(page, '[data-testid="incident-card"] [data-action="IN_PROGRESS"]', "1280x720: Send help button");
    await shot(page, "1280-incident");
    await page.close();
    await context.close();
  }
} catch (error) {
  report.problems.push(`flow aborted: ${error?.stack ?? error}`);
}

await browser.close();
check(report.leaks.length === 0, `no unexpected ntfy.sh requests (${report.leaks.length})`);
writeFileSync(join(out, "report.json"), JSON.stringify(report, null, 2));
console.log(report.checks.join("\n"));
console.log(JSON.stringify({ problems: report.problems, posts: report.posts.length, shots: report.shots.length, out }, null, 2));
process.exit(report.problems.length ? 1 : 0);
