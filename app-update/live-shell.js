(function(){
'use strict';
const button=document.querySelector('#open-marketplace'),status=document.querySelector('#live-status'),cap=window.Capacitor;
if(!button||!status)return;
button.addEventListener('click',async()=>{
 if(!cap?.isNativePlatform?.()||cap.getPlatform?.()!=='android'||!cap.Plugins?.KpmMarketplace){status.textContent='Open this feature in the signed Android app.';return;}
 button.disabled=true;
 try{await cap.Plugins.KpmMarketplace.openMarketplace();status.textContent='Live Marketplace opened inside KPM.';}catch{status.textContent='Could not open the Marketplace. Please try again.';}finally{button.disabled=false;}
});
})();
