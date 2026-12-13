// End-to-end check of the "Try the SOS loop" sandbox on "/", with a real Chrome.
//   node scripts/verify-try.mjs [baseUrl] [outDir]
// Holds SOS with the mouse, a finger and the keyboard, presses Send help, Mark resolved and
// Clear, and asserts every state. Any request that leaves the site (ntfy.sh above all) fails
// the run and is blocked: the sandbox must never reach the live SOS topic.
import { createRequire } from "node:module";
import { existsSync, mkdirSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";

const require = createRequire(import.meta.url);
const globalRoot = join(process.execPath, "../../lib/node_modules");
const puppeteer = require(existsSync(join(globalRoot, "puppeteer-core")) ? join(globalRoot, "puppeteer-core") : "puppeteer-core");
const base = (process.argv[2] ?? "http://localhost:3000").replace(/\/$/, "");
const out = process.argv[3] ?? ".airping/verify-try";
mkdirSync(out, { recursive: true });
const chrome = process.env.CHROME ?? join(homedir(), ".cache/puppeteer/chrome/linux-157.0.8103.38/chrome-linux64/chrome");
const origin = new URL(base).origin;
const problems = [];
const pass = [];
const check = (ok, what) => (ok ? pass : problems).push(what);
const wait = (ms) => new Promise((r) => setTimeout(r, ms));
const IGNORE = [/Download the React DevTools/, /\[HMR\]/, /\[Fast Refresh\]/];

const browser = await puppeteer.launch({ executablePath: chrome, headless: true, args: ["--no-sandbox"] });

async function open(viewport, { reduced = false } = {}) {
  const page = await browser.newPage();
  await page.setViewport(viewport);
  if (reduced) await page.emulateMediaFeatures([{ name: "prefers-reduced-motion", value: "reduce" }]);
  await page.setRequestInterception(true);
  page.on("request", (r) => {
    const url = r.url();
    if (/ntfy\.sh/.test(url)) { problems.push(`request to ntfy: ${r.method()} ${url}`); r.abort(); return; }
    if (!url.startsWith(origin) && !url.startsWith("data:") && !url.startsWith("blob:")) { problems.push(`off-site request: ${url}`); r.abort(); return; }
    r.continue();
  });
  page.on("console", (m) => { if (m.type() === "error" && !IGNORE.some((x) => x.test(m.text()))) problems.push(`console: ${m.text().slice(0, 240)}`); });
  page.on("pageerror", (e) => problems.push(`pageerror: ${e}`));
  page.on("response", (r) => { if (r.status() >= 400) problems.push(`HTTP ${r.status()} ${r.url()}`); });
  await page.goto(base + "/", { waitUntil: "networkidle2", timeout: 90_000 });
  await wait(600);
  return page;
}

const text = (page, sel) => page.$eval(sel, (e) => e.textContent.trim());
const status = (page) => page.$eval(".try-console", (e) => e.dataset.status);
const until = (page, fn, arg, timeout = 6000) => page.waitForFunction(fn, { timeout, polling: 50 }, arg).then(() => true, () => false);
const stepIs = (page, label, timeout) => until(page, (l) => document.querySelector("[data-testid=try-phone-step] span")?.textContent === l, label, timeout);
const consoleIs = (page, s, timeout) => until(page, (v) => document.querySelector(".try-console")?.dataset.status === v, s, timeout);
const shot = (page, name) => page.screenshot({ path: join(out, `${name}.png`) });

async function gotoTry(page) {
  await page.evaluate(() => document.querySelector(".pitch-nav-try").click());
  await wait(700);
}

async function holdCenter(page) {
  const box = await (await page.$("[data-testid=try-hold]")).boundingBox();
  return { x: box.x + box.width / 2, y: box.y + box.height / 2 };
}

/** The full loop, driven from the console. Returns after Resolved. */
async function organizerLoop(page, label, shots = false) {
  check(await consoleIs(page, "BACKEND_RECEIVED"), `${label}: SOS lands on the console`);
  check((await text(page, "[data-testid=try-primary]")) === "Send help", `${label}: primary action reads Send help`);
  check(/SOS from You · \w[\w ]* · battery 64%/.test(await text(page, ".try-wire code")), `${label}: console shows the mesh message text`);
  check(await stepIs(page, "Organizers have it"), `${label}: phone reads Organizers have it`);
  if (shots) await shot(page, `${label}-3-on-console`);
  await page.click("[data-testid=try-primary]");
  await wait(120);
  check((await text(page, "[data-testid=try-primary]")) === "Sending…", `${label}: Send help waits for Festival HQ`);
  if (shots) await shot(page, `${label}-4-sending-help`);
  check(await consoleIs(page, "IN_PROGRESS"), `${label}: console moves to help on the way`);
  check(await stepIs(page, "Help on the way"), `${label}: phone shows Help on the way`);
  check((await text(page, ".try .ph-sos-state h4")) === "Help is coming", `${label}: phone headline Help is coming`);
  check((await text(page, "[data-testid=try-primary]")) === "Mark resolved", `${label}: primary action becomes Mark resolved`);
  if (shots) await shot(page, `${label}-5-help-on-the-way`);
  await page.click("[data-testid=try-primary]");
  check(await consoleIs(page, "RESOLVED"), `${label}: console resolved`);
  check(await stepIs(page, "Resolved"), `${label}: phone shows Resolved`);
  check(await page.$eval("[data-testid=try-primary]", (b) => b.disabled), `${label}: no action left once resolved`);
  if (shots) await shot(page, `${label}-6-resolved`);
}

// ── Desktop, mouse ────────────────────────────────────────────────────────────────────
{
  const page = await open({ width: 1440, height: 900 });
  await gotoTry(page);
  const top = await page.$eval("#try", (e) => Math.round(e.getBoundingClientRect().top));
  check(Math.abs(top) <= 2, `Header "Try SOS" lands on the section (top ${top}px)`);
  const fits = await page.evaluate(() => {
    const r = document.querySelector(".try-stage").getBoundingClientRect();
    return r.bottom <= innerHeight + 1 && document.documentElement.scrollWidth <= innerWidth;
  });
  check(fits, "1440x900: phone, mesh and console fit in one screen, no horizontal overflow");
  await shot(page, "desktop-1-idle");

  const c = await holdCenter(page);
  // Early release: nothing is sent and the ring drains back.
  await page.mouse.move(c.x, c.y);
  await page.mouse.down();
  await wait(700);
  check((await text(page, "[data-testid=try-phone-step] span")) === "Holding…", "Pressing shows Holding…");
  const partial = await page.$$eval(".try .ph-hold-arc", (e) => e.length);
  check(partial === 1, "The ring fills while held");
  await shot(page, "desktop-2-holding");
  await page.mouse.up();
  await wait(600);
  check((await status(page)) === "empty" && (await text(page, "[data-testid=try-phone-step] span")) === "Ready", "Letting go before 2 s sends nothing");
  check(await page.$$eval(".try .ph-hold-arc", (e) => e.length) === 0, "The ring drains back after an early release");

  // Full hold.
  await page.mouse.down();
  await wait(2300);
  await page.mouse.up();
  check(await stepIs(page, "Sent", 500), "Holding 2 s sends the SOS (phone: Sent)");
  check(await page.$$eval(".try-packet", (e) => e.length) >= 1, "A packet travels the mesh");
  await wait(250);
  await shot(page, "desktop-2b-hopping");
  await organizerLoop(page, "desktop", true);

  // Clear resets everything.
  await page.click("[data-testid=try-clear]");
  check(await stepIs(page, "Ready", 1000), "Clear resets the phone");
  check((await status(page)) === "empty", "Clear resets the console");
  check(await page.$$eval(".try-packet", (e) => e.length) === 0, "No packets left after Clear");

  // Stop SOS mid-flight resets, and late timers do not resurrect the alert.
  await page.mouse.move(c.x, c.y);
  await page.mouse.down(); await wait(2250); await page.mouse.up();
  await stepIs(page, "Sent", 500);
  await page.evaluate(() => [...document.querySelectorAll(".try .ph-ink-button")].find((b) => b.textContent === "Stop SOS").click());
  await wait(2600);
  check((await status(page)) === "empty" && (await text(page, "[data-testid=try-phone-step] span")) === "Ready", "Stop SOS mid-flight cancels the loop");

  // Category pills change the message.
  await page.evaluate(() => [...document.querySelectorAll(".try .ph-pills button")].find((b) => b.textContent === "Security").click());
  check(await page.$eval(".try .ph-pills button[aria-pressed=true]", (b) => b.textContent) === "Security", "Category pills are toggle buttons");

  // ── Keyboard: Enter opens the confirmation, Send SOS unlocks after 2 s ──────────────
  await page.focus("[data-testid=try-hold]");
  await page.keyboard.press("Enter");
  await wait(150);
  check(await page.$("[role=dialog][aria-modal=true]") !== null, "Enter opens the Activate SOS? dialog");
  check(await page.$eval("[data-testid=try-confirm-send]", (b) => b.disabled), "Send SOS is locked for 2 s");
  check(await page.evaluate(() => document.activeElement?.textContent === "Cancel"), "Focus moves into the dialog");
  await page.keyboard.press("Escape");
  await wait(100);
  check(await page.$("[role=dialog]") === null, "Escape closes the dialog");
  check(await page.evaluate(() => document.activeElement?.dataset.testid === "try-hold"), "Focus returns to the SOS button");
  await page.keyboard.press("Enter");
  await wait(450);
  await shot(page, "desktop-7-confirm");
  await wait(1700);
  check(!(await page.$eval("[data-testid=try-confirm-send]", (b) => b.disabled)), "Send SOS unlocks after 2 s");
  await page.keyboard.press("Tab");
  check(await page.evaluate(() => document.activeElement?.dataset.testid === "try-confirm-send"), "Tab reaches Send SOS (focus stays in the dialog)");
  await page.keyboard.press("Tab");
  check(await page.evaluate(() => document.activeElement?.textContent === "Cancel"), "Tab wraps inside the dialog");
  await page.keyboard.down("Shift"); await page.keyboard.press("Tab"); await page.keyboard.up("Shift");
  await page.keyboard.press("Enter");
  check(await stepIs(page, "Sent", 600), "Keyboard confirmation sends the SOS");
  check(/Security/.test(await text(page, ".try-wire code")), "The chosen category is in the message");
  check(await page.evaluate(() => document.activeElement?.id === "try-console"), "Focus moves to the console after sending");
  check(await consoleIs(page, "BACKEND_RECEIVED"), "Keyboard: SOS lands on the console");
  // Keyboard-only organizer: Tab from the console to Send help, then Enter.
  await page.keyboard.press("Tab"); // mute toggle
  await page.keyboard.press("Tab"); // Send help
  check(await page.evaluate(() => document.activeElement?.dataset.testid === "try-primary"), "Tab from the console reaches Send help");
  await page.keyboard.press("Enter");
  check(await stepIs(page, "Help on the way"), "Keyboard: Send help reaches the phone");
  const live = await text(page, "[data-testid=try-live]");
  check(live.length > 0, `Live region announces steps ("${live}")`);
  await page.click("[data-testid=try-clear]");

  // The stage's arrow keys must not yank the page back up from the sandbox.
  await gotoTry(page);
  const before = await page.evaluate(() => scrollY);
  await page.evaluate(() => document.activeElement?.blur());
  await page.keyboard.press("PageDown");
  await wait(500);
  check(await page.evaluate((b) => scrollY >= b, before), "PageDown in the sandbox scrolls on, not back into the story");

  // Entry points: SOS scene and final scene link to #try.
  const links = await page.$$eval("a[href='#try']", (as) => as.map((a) => a.textContent.trim()));
  check(links.length >= 3, `Three ways in: ${links.join(" | ")}`);

  // Pause motion: the footer toggle switches to the calm long-form, and back.
  await page.evaluate(() => scrollTo(0, document.querySelector(".pitch-stage").clientHeight * 1.85 * 3));
  await wait(500);
  await page.click(".pitch-pause");
  await wait(500);
  check(await page.$eval("main", (m) => m.dataset.reduced) === "true", "Pause motion switches the page to reduced mode");
  check(await page.$$eval(".pitch-copy[aria-hidden=false]", (e) => e.length) === 9, "Paused: all nine scenes readable");
  const sosTop = await page.$eval("#sos", (e) => e.getBoundingClientRect().top);
  check(Math.abs(sosTop) < 120, `Paused on the same scene (SOS at ${Math.round(sosTop)}px)`);
  await shot(page, "desktop-8-paused");
  await page.click(".pitch-paused button");
  await wait(500);
  check(await page.$eval("main", (m) => m.dataset.reduced) === "false", "Play motion brings the stage back");
  await page.evaluate(() => localStorage.removeItem("airping-motion"));
  await page.close();
}

// ── Phones: touch hold at 390, 360 and 430 ────────────────────────────────────────────
for (const [w, h] of [[390, 844], [360, 740], [430, 932]]) {
  const page = await open({ width: w, height: h, isMobile: true, hasTouch: true, deviceScaleFactor: 2 });
  await gotoTry(page);
  await shot(page, `phone${w}-1-idle`);
  const overflow = await page.evaluate((vw) => document.documentElement.scrollWidth > vw || innerWidth > vw, w);
  check(!overflow, `${w}x${h}: no horizontal overflow`);
  const header = await page.$$eval(".pitch-nav a", (as) => as.filter((a) => a.offsetParent).map((a) => {
    const r = a.getBoundingClientRect();
    return { t: a.textContent, right: r.right };
  }));
  check(header.some((a) => a.t === "Try SOS") && header.every((a) => a.right <= w), `${w}: header shows Try SOS and fits`);
  const c = await holdCenter(page);
  await page.touchscreen.touchStart(c.x, c.y);
  await wait(2300);
  await page.touchscreen.touchEnd();
  check(await stepIs(page, "Sent", 600), `${w}: a 2 s touch hold sends`);
  if (w === 390) {
    await wait(300);
    await shot(page, "phone390-2-sent");
  }
  check(await consoleIs(page, "BACKEND_RECEIVED"), `${w}: console receives`);
  if (w === 390) {
    await page.$eval(".try-console", (e) => e.scrollIntoView({ block: "end" }));
    await wait(400);
    await shot(page, "phone390-3-console");
  }
  await page.tap("[data-testid=try-primary]");
  check(await stepIs(page, "Help on the way"), `${w}: tap Send help reaches the phone`);
  await page.tap("[data-testid=try-primary]");
  check(await stepIs(page, "Resolved"), `${w}: tap Mark resolved reaches the phone`);
  if (w === 390) {
    await page.$eval(".try-console", (e) => e.scrollIntoView({ block: "end" }));
    await wait(400);
    await shot(page, "phone390-4-resolved");
    await page.$eval(".try-outro", (e) => e.scrollIntoView({ block: "center" }));
    await wait(300);
    await shot(page, "phone390-5-outro");
  }
  await page.close();
}

// ── Reduced motion: same loop, no travel ──────────────────────────────────────────────
{
  const page = await open({ width: 1440, height: 900 }, { reduced: true });
  await gotoTry(page);
  const c = await holdCenter(page);
  await page.mouse.move(c.x, c.y);
  await page.mouse.down(); await wait(2300); await page.mouse.up();
  check(await stepIs(page, "Sent", 600), "Reduced: hold still works");
  check(await page.$$eval(".try-packet", (e) => e.length) === 0, "Reduced: no packet travel");
  check(await page.$$eval(".try-leg", (e) => e.length) >= 1, "Reduced: the leg in flight is shown still");
  await organizerLoop(page, "reduced");
  await shot(page, "reduced-resolved");
  await page.close();
}

await browser.close();
console.log(JSON.stringify({ passed: pass.length, pass, problems }, null, 2));
process.exit(problems.length ? 1 : 0);
