/* Starts an isolated production server and checks existing console/SOS behavior.
   Requires a production build, Node 24, and optional Playwright (same configuration as check-pitch.cjs).
   All generated credentials stay in process memory; test database is temporary. */
const assert = require('node:assert/strict');
const { generateKeyPairSync, randomBytes, randomUUID } = require('node:crypto');
const { mkdtempSync, rmSync } = require('node:fs');
const { tmpdir } = require('node:os');
const { join } = require('node:path');
const { spawn } = require('node:child_process');
const { once } = require('node:events');
const { chromium } = require(process.env.AIRPING_PLAYWRIGHT_MODULE || 'playwright');

(async()=> {
  const dir=mkdtempSync(join(tmpdir(),'airping-pitch-console-'));
  const gateway=randomUUID(), token=randomBytes(32).toString('base64url');
  const {privateKey}=generateKeyPairSync('rsa',{modulusLength:3072});
  const origin='http://127.0.0.1:3200';
  const env={...process.env,AIRPING_SOS_DB:join(dir,'sos.sqlite'),AIRPING_DASHBOARD_ORIGIN:origin,
    AIRPING_GATEWAY_TOKENS:JSON.stringify({[gateway]:token}),
    AIRPING_SOS_SIGNING_KEY:privateKey.export({type:'pkcs8',format:'der'}).toString('base64url')};
  delete env.AIRPING_ANDROID_DOWNLOAD_URL;
  const server=spawn(process.execPath,['node_modules/next/dist/bin/next','start','--hostname','127.0.0.1','--port','3200'],{env,stdio:['ignore','ignore','pipe']});
  let stderr=''; server.stderr.on('data',chunk=>{stderr+=chunk.toString();});
  let browser;
  try {
    let ready=false;
    for(let i=0;i<60;i++) {
      if(server.exitCode!==null) throw Error('Production server failed: '+stderr);
      try { if((await fetch(origin)).ok) {ready=true;break;} }catch{}
      await new Promise(resolve=>setTimeout(resolve,250));
    }
    assert.ok(ready,'Production server is ready');
    const pitch=spawn(process.execPath,['scripts/check-pitch.cjs'],{env:{...env,AIRPING_PITCH_ORIGIN:origin},stdio:'inherit'});
    assert.equal((await once(pitch,'exit'))[0],0,'Production pitch browser checks');
    const smoke=spawn(process.execPath,['scripts/smoke-sos.mjs'],{env,stdio:'inherit'});
    assert.equal((await once(smoke,'exit'))[0],0,'Existing real API/SSE/gateway acknowledgement smoke test');
    browser=await chromium.launch({executablePath:process.env.AIRPING_BROWSER||undefined,headless:true});
    const page=await browser.newPage({viewport:{width:1440,height:900}});
    const errors=[]; page.on('pageerror',error=>errors.push(error.message));
    // Never replay the public demo feed or include anyone else's participant data.
    await page.route('https://ntfy.sh/**',route=>route.fulfill({status:200,body:'',contentType:'application/x-ndjson'}));
    await page.goto(origin+'/organizer-login');
    await page.getByRole('link',{name:'Open local organizer console'}).click();
    await page.getByRole('heading',{name:'Zones',exact:true}).waitFor();
    await page.locator('.leaflet-container').waitFor();
    const incident={id:randomUUID(),participantId:randomUUID(),displayName:'Synthetic presentation check',category:'SECURITY',createdAt:Date.now(),expiresAt:Date.now()+60_000,gatewayReceivedAt:Date.now(),version:1,proof:randomBytes(32).toString('hex')};
    const created=await fetch(origin+'/api/sos',{method:'POST',headers:{'content-type':'application/json','x-airping-gateway':gateway,authorization:'Bearer '+token},body:JSON.stringify(incident)});
    assert.equal(created.status,201);
    const details=page.getByRole('region',{name:'SOS alert details'});
    await details.getByRole('button',{name:'Acknowledge',exact:true}).click();
    await details.getByRole('button',{name:'Help is on the way',exact:true}).click();
    await details.getByRole('button',{name:'Mark resolved',exact:true}).click();
    await details.getByText('Resolved',{exact:true}).waitFor();
    const saved=await (await fetch(origin+'/api/sos/'+incident.id)).json();
    assert.equal(saved.status,'RESOLVED'); assert.equal(saved.location,null);
    assert.deepEqual(errors,[]);
    console.log('PASS: local organizer entry, real map mount, live SSE incident, browser acknowledgement/in-progress/resolution, durable backend state, SOS location stays null.');
  } finally {
    if(browser) await browser.close();
    server.kill('SIGTERM'); if(server.exitCode===null) await once(server,'exit');
    rmSync(dir,{recursive:true,force:true});
  }
})().catch(error=>{console.error(error);process.exitCode=1;});
