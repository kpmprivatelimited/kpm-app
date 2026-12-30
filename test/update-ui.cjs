const {chromium}=require('playwright');
const assert=require('node:assert/strict'),fs=require('node:fs'),http=require('node:http');
(async()=>{
 const files={'/update.js':fs.readFileSync('app-update/update.js'),' /update.css':fs.readFileSync('app-update/update.css')};
 const server=http.createServer((req,res)=>{
 const data=req.url==='/update.js'?files['/update.js']:req.url==='/update.css'?files[' /update.css']:null;
 if(data){res.setHeader('Content-Type',req.url.endsWith('.js')?'text/javascript':'text/css');res.end(data);}
 else{res.setHeader('Content-Type','text/html');res.end('<!doctype html><html><head><link rel="stylesheet" href="/update.css"></head><body><main>Existing page preserved</main><script src="/update.js"></script></body></html>');}});
 await new Promise(r=>server.listen(0,'127.0.0.1',r));
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM_EXECUTABLE||undefined,headless:true,args:['--no-sandbox']});
 let n=0;
 try{
 const url='http://127.0.0.1:'+server.address().port;
 const plain=await browser.newPage();await plain.goto(url);assert.equal(await plain.getByRole('button',{name:'App updates'}).count(),0);n++;await plain.close();
 const page=await browser.newPage({viewport:{width:390,height:844}});
 await page.addInitScript(()=>{
   window.scenario='available';window.handoffs=0;
   const installed={versionName:'1.0.2',versionCode:2,channel:'marketplace-apk'};
   window.Capacitor={isNativePlatform:()=>true,getPlatform:()=> 'android',Plugins:{KpmUpdate:{
     installed:async()=>installed,
     check:async()=>{if(window.scenario==='throw')throw Error('offline'); const state=window.scenario;return {installed,state,message:state==='available'?'A newer verified release listing is available.':state==='current'?'This verified release is already installed.':state==='unsupported'?'Use Google Play for this installation.':'No verified update has been published.',...(state==='available'?{available:{versionCode:3,versionName:'1.0.3',apkSize:1048576}}:{})}},
     openVerifiedUpdate:async()=>{window.handoffs++;if(window.scenario==='expired')throw Error('expired');}
   }}};
 });
 await page.goto(url);await page.getByRole('button',{name:'Update available'}).waitFor();n++;await page.getByRole('button',{name:'Update available'}).click();
 await page.getByRole('status').filter({hasText:'newer verified'}).waitFor();
 assert.match(await page.locator('#kpm-update-installed').textContent(),/1.0.2.*build 2/);n++;
 assert.equal(await page.getByRole('button',{name:'Update Now'}).isVisible(),true);n++;
 await page.getByRole('button',{name:'Update Now'}).click();await page.getByRole('status').filter({hasText:'has not been updated yet'}).waitFor();assert.equal(await page.evaluate(()=>window.handoffs),1);n++;
 for(const scenario of ['current','unsupported','unverified','throw','available']){
  await page.evaluate(s=>window.scenario=s,scenario);
  await page.locator('#kpm-update-check').click();
  await page.waitForFunction(()=>!document.querySelector('#kpm-update-check').disabled);
  assert.equal(await page.getByRole('button',{name:'Update Now'}).isVisible(),scenario==='available');n++;
  if(scenario==='throw'){assert.match(await page.getByRole('status').textContent(),/connection/);n++;}
 }
 await page.evaluate(()=>window.scenario='expired');await page.getByRole('button',{name:'Update Now'}).click();await page.getByRole('status').filter({hasText:'expired'}).waitFor();n++;
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);n++;
 await page.getByRole('button',{name:'Close'}).click();assert.equal(await page.getByRole('dialog').isVisible(),false);n++;
 console.log(n+' Android update-screen assertions passed with synthetic native bridge and actual Chromium.');
 }finally{await browser.close();server.close();}
})().catch(e=>{console.error(e.message);process.exitCode=1});
