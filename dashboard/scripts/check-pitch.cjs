/* Optional browser check: npm install --no-save --package-lock=false playwright
   AIRPING_BROWSER=/usr/bin/google-chrome node scripts/check-pitch.cjs
   A custom module path is supported for machines with preinstalled tooling. */
const assert = require('node:assert/strict');
const { chromium } = require(process.env.AIRPING_PLAYWRIGHT_MODULE || 'playwright');
const base = process.env.AIRPING_PITCH_ORIGIN || 'http://127.0.0.1:3000';
const ids = ['signal','network','messages','groups','compass','meeting','sos','organizers','connected'];
(async () => {
  const browser = await chromium.launch({executablePath:process.env.AIRPING_BROWSER || undefined,headless:true});
  const context = await browser.newContext({viewport:{width:1920,height:1080}});
  const errors = [], external = [];
  const page = await context.newPage();
  page.on('pageerror', e => errors.push(e.message));
  page.on('request', req => { if (!req.url().startsWith(base) && !req.url().startsWith('data:')) external.push(req.url()); });
  try {
    await page.goto(base); await page.locator('canvas').waitFor();
    await page.waitForFunction(()=>[...document.querySelectorAll('.pitch-art img')].every(img=>img.complete && img.naturalWidth>0));
    const film = page.locator('.pitch-film-frame');
    const step = await page.evaluate(()=>document.querySelector('#network').offsetTop);
    assert.ok(step >= 1.8 * 1080 && step <= 1.9 * 1080,'Chapter distance increased by about 65%');
    const first = await page.locator('canvas').evaluate(el => el.toDataURL());
    for (let i=0;i<ids.length;i++) {
      if (i) await page.keyboard.press('ArrowRight');
      await page.waitForTimeout(80);
      assert.equal(await page.locator('.pitch-rail a[aria-current]').getAttribute('href'), '#'+ids[i]);
      assert.equal(await page.locator('.pitch-copy[aria-hidden=false]').count(),1);
      const box = await page.locator('.pitch-copy[aria-hidden=false]').boundingBox();
      assert.ok(box.y>=75 && box.y+box.height<1040, `Desktop chapter ${ids[i]} remains readable`);
      await page.screenshot({path:`/tmp/airping-v2-1920-${ids[i]}.png`});
    }
    assert.equal(await page.locator('.pitch-actions a').count(),2);
    await page.keyboard.press('ArrowLeft'); await page.waitForTimeout(80);
    assert.equal(await page.locator('.pitch-rail a[aria-current]').getAttribute('href'),'#organizers');
    await page.keyboard.press('Home'); await page.waitForTimeout(80);
    assert.equal(await page.locator('canvas').evaluate(el => el.toDataURL()),first,'Reverse scroll restores the exact opening visualization');
    const scrollToChapter = async (position) => {
      await page.evaluate(([distance, progress]) => scrollTo(0,distance*progress),[step,position]);
      await page.waitForTimeout(210);
    };
    await scrollToChapter(.28);
    const earlyFilm = Number(await film.getAttribute('data-frame'));
    assert.ok(earlyFilm > 0);
    await page.screenshot({path:'/tmp/airping-v2-1920-hero-scrub.png'});
    await scrollToChapter(.64);
    const laterFilm = Number(await film.getAttribute('data-frame'));
    assert.ok(laterFilm > earlyFilm);
    await scrollToChapter(.28);
    assert.equal(Number(await film.getAttribute('data-frame')),earlyFilm,'Hero film reverses with scroll');
    await scrollToChapter(1.05);
    const packetA=await page.locator('canvas').evaluate(el=>el.toDataURL());
    await page.mouse.wheel(0,100);
    await page.waitForTimeout(210);
    assert.equal(await page.locator('.pitch-rail a[aria-current]').getAttribute('href'),'#network','A short wheel gesture stays in the chapter');
    assert.notEqual(await page.locator('canvas').evaluate(el=>el.toDataURL()),packetA);
    await scrollToChapter(1.05);
    assert.equal(await page.locator('canvas').evaluate(el=>el.toDataURL()),packetA,'Fractional scroll is reversible');
    for (const [phase, suffix] of [[.85,'relay-break'],[2.38,'receipt'],[3.22,'group-arrives'],[5.28,'meeting-shift'],[6.28,'sos-return'],[7.25,'dashboard-actions'],[7.87,'logo-pulse']]) {
      await scrollToChapter(phase);
      await page.screenshot({path:`/tmp/airping-v2-1920-${suffix}.png`});
    }
    await page.keyboard.press('End'); await page.waitForTimeout(80);
    await page.getByRole('link',{name:'Download for Android',exact:true}).click();
    await page.getByRole('heading',{name:'The next connection is coming.'}).waitFor();
    await page.goBack(); await page.getByRole('link',{name:'Organizer Login',exact:true}).click();
    await page.getByRole('link',{name:'Open local organizer console'}).waitFor();
    const remote=await context.request.get(base+'/dashboard',{headers:{host:'festival.example'},maxRedirects:0});
    assert.equal(remote.status(),307); assert.ok(remote.headers().location.endsWith('/organizer-login'));
    const legacy=await context.request.get(base+'/sos-live.html',{headers:{host:'festival.example'},maxRedirects:0}); assert.equal(legacy.status(),307);
    const denied=await context.request.get(base+'/api/sos',{headers:{host:'festival.example'}}); assert.equal(denied.status(),403);
    assert.deepEqual(external,[],'Public pitch uses local assets and makes no live API requests');
    for (const viewport of [{width:390,height:844},{width:1280,height:720}]) {
      await page.setViewportSize(viewport); await page.goto(base);
      for (let i=0;i<ids.length;i++) {
        if(i) await page.keyboard.press('ArrowRight'); await page.waitForTimeout(60);
        assert.ok(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),'No horizontal overflow');
        const box=await page.locator('.pitch-copy[aria-hidden=false]').boundingBox();
        assert.ok(box.x>=0 && box.x+box.width<=viewport.width, `Chapter ${ids[i]} fits width`);
        if (viewport.height===720) assert.ok(box.y+box.height<viewport.height-45,`Laptop chapter ${ids[i]} fits height`);
        await page.screenshot({path:`/tmp/airping-v2-${viewport.width}-${ids[i]}.png`});
      }

    }
    await page.emulateMedia({reducedMotion:'reduce'}); await page.goto(base);
    await page.locator('.pitch[data-reduced=true]').waitFor();
    assert.equal(await page.locator('.pitch-copy[aria-hidden=false]').count(),9);
    assert.equal(await page.locator('.pitch-film-frame').count(),0);
    assert.ok(await page.locator('.pitch-track').evaluate(el=>getComputedStyle(el).height!== '0px'));
    await page.getByRole('link',{name:'Get connected'}).click();
    await page.getByRole('link',{name:'Organizer Login',exact:true}).waitFor({state:'visible'});
    assert.deepEqual(errors,[]);
    console.log('PASS: all chapters, forward/reverse determinism, scroll packets, laptop/mobile layouts, reduced motion, download fallback, organizer entry, remote console/API guards, no external pitch requests or browser errors.');
  } finally {await browser.close();}
})().catch(error=>{console.error(error);process.exitCode=1;});
