const {chromium}=require('playwright'),assert=require('node:assert/strict'),fs=require('node:fs');
(async()=>{
 const source=fs.readFileSync('native/android/KpmMarketplaceActivity.java','utf8');
 const line=source.match(/String script=("(?:[^"\\]|\\.)*")\+JSONObject\.quote\(key\)\+("(?:[^"\\]|\\.)*");/);
 assert.ok(line,'exact native session script');
 const key='__kpmCheck_fixture';
 const script=JSON.parse(line[1])+JSON.stringify(key)+JSON.parse(line[2]);
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM_EXECUTABLE||undefined,headless:true,args:['--no-sandbox']});
 let assertions=0;
 try{
 for(const fixture of ['no-auth','login-gate','missing-user','expired','wrong-id','wrong-role','logout-during','network-error','customer','partner','admin']){
  const page=await browser.newPage();
  await page.goto('about:blank');
  await page.evaluate(f=>{
   const role=['customer','partner','admin'].includes(f)?f:'customer';
   let user={id:'fixture-account',role};window.calls=[];
   if(f==='no-auth')return;
   if(f==='login-gate'){const g=document.createElement('div');g.id='kpm-login-gate';document.body.append(g);}
   if(f==='missing-user')user=null;
   window.KPMAuth={getUser:()=>user,request:async(path,options)=>{
    window.calls.push({path,method:options.method,cache:options.cache});
    if(f==='network-error')throw Error('test');
    if(f==='logout-during')user=null;
    return {ok:f!=='expired',json:async()=>({user:{id:f==='wrong-id'?'other':'fixture-account',role:f==='wrong-role'?'partner':role}})};
   }};
  },fixture);
  await page.evaluate(script);
  await page.waitForFunction(k=>typeof window[k]==='boolean',key);
  const result=await page.evaluate(k=>({verified:window[k],calls:window.calls}),key);
  assert.equal(result.verified,['customer','partner','admin'].includes(fixture),fixture);assertions++;
  if(result.calls?.length){assert.deepEqual(result.calls,[{path:'/api/auth/account/me',method:'GET',cache:'no-store'}]);assertions++;}
  else assert.ok(['no-auth','login-gate','missing-user'].includes(fixture));
  await page.close();
 }
 const idle=source.match(/String idleScript=("(?:[^"\\]|\\.)*");/);assert.ok(idle);
 const idleJs=JSON.parse(idle[1]);
 for(const fixture of ['idle','cart','pending-payment','order-request','malformed']){
  const p=await browser.newPage();
  // sessionStorage needs a real origin; route a local synthetic document.
  await p.route('https://fixture.invalid/**',r=>r.fulfill({body:'<html><body>fixture</body></html>',contentType:'text/html'}));
  await p.goto('https://fixture.invalid/');
  await p.evaluate(f=>{if(f==='cart')sessionStorage.setItem('kpm-bag','[{}]');if(f==='pending-payment')sessionStorage.setItem('kpm-pending-fixture','{}');if(f==='order-request')sessionStorage.setItem('kpm-order-request-fixture','id');if(f==='malformed')sessionStorage.setItem('kpm-bag','bad-json');},fixture);
  assert.equal(await p.evaluate(idleJs),fixture==='idle',fixture);assertions++;await p.close();
 }
 // Structural guards: no exported update UI, no remote native bridge.
 assert.ok(source.includes('settingsButton.setVisibility(android.view.View.GONE)'));
 assert.ok(source.includes('verifyIdleSession(stillSignedIn->'));
 assert.ok(!source.includes('addJavascriptInterface('));
 assert.ok(!fs.readFileSync('android-shell/index.html','utf8').includes('app-update/update.js'));
 assertions+=4;
 console.log(assertions+' actual session-gate JS and structural assertions passed.');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exit(1)});
