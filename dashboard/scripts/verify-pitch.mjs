// Functional check of the pitch page "/" with a real Chrome (puppeteer-core). Read-only:
// any request to ntfy.sh fails the run (the pitch must never touch the live SOS topic).
//   node scripts/verify-pitch.mjs [baseUrl]
import { createRequire } from "node:module";
import { existsSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";

const require = createRequire(import.meta.url);
const globalRoot = join(process.execPath, "../../lib/node_modules");
const puppeteer = require(existsSync(join(globalRoot, "puppeteer-core")) ? join(globalRoot, "puppeteer-core") : "puppeteer-core");
const base = (process.argv[2] ?? "http://localhost:3000").replace(/\/$/, "");
const chrome = process.env.CHROME ?? join(homedir(), ".cache/puppeteer/chrome/linux-157.0.8103.38/chrome-linux64/chrome");
const IDS = ["signal", "network", "messages", "sos", "organizers", "help", "next", "why", "connected"];
const problems = [];
const pass = [];
const check = (ok, what) => (ok ? pass : problems).push(what);
const wait = (ms) => new Promise((r) => setTimeout(r, ms));

const browser = await puppeteer.launch({ executablePath: chrome, headless: true, args: ["--no-sandbox"] });
async function open(viewport, reduced = false) {
  const page = await browser.newPage();
  await page.setViewport(viewport);
  if (reduced) await page.emulateMediaFeatures([{ name: "prefers-reduced-motion", value: "reduce" }]);
  await page.setRequestInterception(true);
  page.on("request", (r) => {
    if (/ntfy\.sh/.test(r.url())) { problems.push(`request to ntfy: ${r.url()}`); r.abort(); } else r.continue();
  });
  page.on("console", (m) => { if (m.type() === "error") problems.push(`console: ${m.text().slice(0, 200)}`); });
  page.on("pageerror", (e) => problems.push(`pageerror: ${e}`));
  page.on("response", (r) => { if (r.status() >= 400) problems.push(`HTTP ${r.status()} ${r.url()}`); });
  await page.goto(base + "/", { waitUntil: "networkidle2", timeout: 90_000 });
  await wait(800);
  return page;
}
const counter = (page) => page.$eval(".pitch-counter", (e) => e.textContent.replace(/\s/g, ""));
const stageAt = (page, position) => page.evaluate((s) => scrollTo(0, Math.round(document.querySelector(".pitch-stage").clientHeight * 1.85 * s)), position);

// Keyboard, anchors, reverse scrubbing, final actions.
{
  const page = await open({ width: 1440, height: 900 });
  for (let i = 0; i < 8; i++) { await page.keyboard.press("ArrowRight"); await wait(200); }
  check(await counter(page) === "9/9", "ArrowRight x8 reaches 9 / 9");
  await page.keyboard.press("Home"); await wait(250);
  check(await counter(page) === "1/9", "Home returns to 1 / 9");
  await page.keyboard.press("End"); await wait(250);
  check(await counter(page) === "9/9", "End jumps to 9 / 9");
  const ids = await page.$$eval(".pitch-anchor", (as) => as.map((a) => a.id));
  check(JSON.stringify(ids) === JSON.stringify(IDS), "Scene anchors are in story order");
  await stageAt(page, 3.3); await wait(600);
  const reached = await page.$$eval(".pitch-sos .ph-tl-row.is-reached", (e) => e.length);
  check(reached === 2, "SOS scene reaches 'Organizers have it' late in the scene");
  await stageAt(page, 2.8); await wait(600);
  const ready = await page.$eval(".pitch-sos .ph-sos-ready", (e) => Number(getComputedStyle(e).opacity));
  check(ready > .99, "Scrubbing back returns the phone to the hold button");
  await stageAt(page, 5.42); await wait(600);
  check((await page.$eval(".pitch-sos .ph-sos-state h4", (e) => e.textContent)) === "Resolved", "Help scene ends on Resolved");
  await stageAt(page, 8); await wait(800);
  const actions = await page.$$eval(".pitch-final a", (as) => as.map((a) => [a.getAttribute("href"), a.hasAttribute("download")]));
  check(actions.some(([h, d]) => /\.apk$/.test(h) && d), "APK download link with download attribute");
  check(actions.some(([h]) => h === "/dashboard"), "Open the dashboard link");
  check(!(await page.$eval(".pitch-final", (e) => e.inert)), "Final actions are interactive once assembled");
  const text = await page.evaluate(() => document.body.innerText.toLowerCase());
  check(!/encrypted|priority/.test(text), "No 'encrypted' or 'priority' claims on the page");
  await page.close();
}

// Every scene fits without horizontal overflow at phone, laptop and desktop sizes.
for (const viewport of [{ width: 390, height: 844, isMobile: true, hasTouch: true }, { width: 1280, height: 720 }, { width: 1440, height: 900 }]) {
  const page = await open(viewport);
  for (let i = 0; i < IDS.length; i++) {
    await stageAt(page, i); await wait(350);
    const fit = await page.evaluate(() => {
      const copy = document.querySelector(".pitch-copy[aria-hidden=false]").getBoundingClientRect();
      const footer = document.querySelector(".pitch-footer").getBoundingClientRect();
      return { overflow: document.documentElement.scrollWidth > innerWidth, inside: copy.left >= 0 && copy.right <= innerWidth, aboveFooter: copy.bottom <= footer.top + 1 };
    });
    check(!fit.overflow && fit.inside && fit.aboveFooter, `${viewport.width}x${viewport.height} ${IDS[i]} fits`);
  }
  await page.close();
}

// Reduced motion: one readable column with every scene and its product.
{
  const page = await open({ width: 1440, height: 900 }, true);
  check(await page.$$eval(".pitch-copy[aria-hidden=false]", (e) => e.length) === 9, "Reduced motion shows all 9 scenes");
  check(await page.$$eval(".pitch-product-inline", (e) => e.length) === 4, "Reduced motion keeps the 4 product visuals");
  check(await page.$$eval(".pitch-film-frame", (e) => e.length) === 0, "Reduced motion drops the film scrub");
  await page.close();
}

await browser.close();
console.log(JSON.stringify({ passed: pass.length, problems }, null, 2));
process.exit(problems.length ? 1 : 0);
