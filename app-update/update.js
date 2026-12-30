(function(){
  'use strict';
  // This script is bundled into Android only; there is no browser/PWA APK bridge.
  const cap=window.Capacitor;
  if(!cap || cap.getPlatform?.()!=='android' || !cap.isNativePlatform?.())return;
  const native=cap.Plugins?.KpmUpdate;
  if(!native)return;
  const main=document.createElement('button');
  main.type='button'; main.textContent='App updates'; main.className='kpm-update-trigger';
  const dialog=document.createElement('dialog');dialog.className='kpm-update-dialog';dialog.setAttribute('aria-labelledby','kpm-update-title');
  dialog.innerHTML='<h2 id="kpm-update-title">App updates</h2><p id="kpm-update-installed"></p><p id="kpm-update-status" role="status" aria-live="polite"></p><p id="kpm-update-details" hidden></p><div class="kpm-update-actions"><button type="button" id="kpm-update-check">Check for updates</button><button type="button" id="kpm-update-now" hidden>Update Now</button><button type="button" id="kpm-update-close">Close</button></div>';
  document.body.append(main,dialog);
  const get=id=>dialog.querySelector('#kpm-update-'+id),check=get('check'),now=get('now'),status=get('status'),installed=get('installed'),details=get('details');
  let inFlight=false,lastCheck=0;
  const showInstalled=i=>{installed.textContent=i?.versionName&&Number.isInteger(i.versionCode)?'Installed version '+i.versionName+' (build '+i.versionCode+')':'Installed version unavailable.';};
  const render=r=>{
    showInstalled(r.installed);
    status.textContent=r.message||'Unable to verify update.';
    now.hidden=r.state!=='available';details.hidden=now.hidden;
    if(!now.hidden){details.textContent='Available: '+r.available.versionName+' (build '+r.available.versionCode+'), '+(r.available.apkSize/1048576).toFixed(1)+' MB. Download in KPM and confirm the in-place update in Android.';}
    check.textContent=r.state==='retry'?'Retry':'Check for updates';
    main.textContent=r.state==='available'?'Update available':'App updates';
    main.setAttribute('aria-label',main.textContent);
  };
  async function refresh(){
    if(inFlight)return;inFlight=true;lastCheck=Date.now();check.disabled=true;now.hidden=true;details.hidden=true;status.textContent='Checking for a verified release…';
    try{render(await native.check());}catch{render({state:'retry',message:'Could not check for updates. Check your connection and try again.'});}
    finally{inFlight=false;check.disabled=false;}
  }
  main.addEventListener('click',async()=>{dialog.showModal();now.hidden=true;details.hidden=true;status.textContent='Check for the latest approved Android release.';try{showInstalled(await native.installed());}catch{showInstalled(null);}await refresh();});
  check.addEventListener('click',refresh);
  now.addEventListener('click',async()=>{
    if(inFlight)return;now.hidden=true;details.hidden=true;check.disabled=true;inFlight=true;
    status.textContent='Downloading and verifying the signed update…';
    try{const result=await native.openVerifiedUpdate();status.textContent=result?.state==='permission'?'Allow updates from KPM in Android settings, return here, then check again.':'Verified update ready. Confirm the Android update. The app has not been updated yet.';}
    catch{status.textContent='Update expired or could not be verified. Check again.';}
    finally{check.disabled=false;inFlight=false;}
  });
  get('close').addEventListener('click',()=>dialog.close());
  refresh();
  document.addEventListener('visibilitychange',()=>{if(document.visibilityState==='visible'&&Date.now()-lastCheck>=15*60*1000)refresh();});
})();
