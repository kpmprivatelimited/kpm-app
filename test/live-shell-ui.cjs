const {chromium}=require('playwright');
const assert=require('node:assert/strict'),fs=require('node:fs'),http=require('node:http');
(async()=>{
 const allowed={'/':'android-shell/index.html','/shell.css':'android-shell/shell.css','/icon.png':'android-shell/brand-icon.png','/app-update/update.js':'app-update/update.js','/app-update/live-shell.js':'app-update/live-shell.js','/app-update/update.css':'app-update/update.css'};
 const server=http.createServer((req,res)=>{const f=allowed[req.url];if(!f){res.writeHead(404);res.end();return;}res.setHeader('Content-Type',f.endsWith('.js')?'text/javascript':f.endsWith('.css')?'text/css':f.endsWith('.png')?'image/png':'text/html');res.end(fs.readFileSync(f));});
 await new Promise(r=>server.listen(0,'127.0.0.1',r));const browser=await chromium.launch({executablePath:process.env.CHROMIUM_EXECUTABLE||undefined,headless:true,args:['--no-sandbox']});
 try{
 const page=await browser.newPage({viewport:{width:390,height:844}});
 await page.addInitScript(()=>{window.launches=0;window.checks=0;window.Capacitor={isNativePlatform:()=>true,getPlatform:()=> 'android',Plugins:{KpmMarketplace:{openMarketplace:async(...args)=>{if(args.length)throw Error('unexpected args');window.launches++;}},KpmUpdate:{installed:async()=>({versionName:'1.0.10',versionCode:10}),check:async()=>{window.checks++;return {state:'available',message:'New release',installed:{versionName:'1.0.10',versionCode:10},available:{versionName:'1.0.11',versionCode:11,apkSize:1024}}},openVerifiedUpdate:async()=>{}}}}});
 await page.goto('http://127.0.0.1:'+server.address().port);
 await page.getByRole('button',{name:'Update available'}).waitFor();assert.ok(await page.evaluate(()=>window.checks>=1));
 await page.getByRole('button',{name:'Open KPM E-commerce'}).click();assert.equal(await page.evaluate(()=>window.launches),1);
 await page.getByText('Live Marketplace opened inside KPM.').waitFor();
 await page.getByRole('button',{name:'Update available'}).click();await page.getByRole('button',{name:'Update Now'}).waitFor();
 assert.equal(await page.evaluate(()=>document.documentElement.scrollWidth<=innerWidth),true);
 console.log('6 new Android-shell UI assertions passed.');
 }finally{await browser.close();await new Promise(r=>server.close(r))}
})().catch(e=>{console.error(e);process.exit(1)});
