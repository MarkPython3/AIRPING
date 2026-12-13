// Renders og.html to public/og.png (1200x630). Offline: it loads only local files.
//   node scripts/og/render-og.mjs
import { createRequire } from "node:module";
import { existsSync } from "node:fs";
import { homedir } from "node:os";
import { dirname, join } from "node:path";
import { fileURLToPath, pathToFileURL } from "node:url";
const here = dirname(fileURLToPath(import.meta.url));
const require = createRequire(import.meta.url);
const globalRoot = join(process.execPath, "../../lib/node_modules");
const puppeteer = require(existsSync(join(globalRoot, "puppeteer-core")) ? join(globalRoot, "puppeteer-core") : "puppeteer-core");
const chrome = process.env.CHROME ?? join(homedir(), ".cache/puppeteer/chrome/linux-157.0.8103.38/chrome-linux64/chrome");
const browser = await puppeteer.launch({ executablePath: chrome, headless: true, args: ["--no-sandbox", "--allow-file-access-from-files"] });
const page = await browser.newPage();
await page.setViewport({ width: 1200, height: 630, deviceScaleFactor: 1 });
await page.goto(pathToFileURL(join(here, "og.html")).href, { waitUntil: "load" });
await page.waitForSelector("body[data-ready]");
const out = join(here, "../../public/og.png");
await page.screenshot({ path: out, type: "png" });
await browser.close();
console.log("wrote", out);
