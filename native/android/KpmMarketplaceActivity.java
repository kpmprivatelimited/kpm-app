package com.kpm.marketplace;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.net.Uri;
import android.net.http.SslError;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import java.io.File;
import android.util.Base64;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.webkit.CookieManager;
import android.webkit.PermissionRequest;
import android.webkit.SslErrorHandler;
import android.webkit.ValueCallback;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;
import org.json.JSONObject;
import org.json.JSONTokener;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** Real live website in a separate native Activity. Never a Capacitor WebView.
 * It has no JavascriptInterface or native message bridge. */
public final class KpmMarketplaceActivity extends Activity {
    private static final int PICK=101, SAVE=102, MEDIA=103, MAX_BLOB=16*1024*1024;
    private WebView web;
    private ProgressBar progress;
    private TextView notice;
    private Button settingsButton;
    private boolean sessionValidated=false, sessionChecking=false, settingsBusy=false, resumed=false;
    private long lastUpdateCheck=-1,lastSessionCheck=-1;
    private final Runnable sessionWatch=()->checkSessionVisibility();
    private interface SessionCallback {void accept(boolean verified);}
    private ValueCallback<Uri[]> picker;
    private PermissionRequest mediaRequest;
    private byte[] pendingDownload;
    private boolean readingBlob=false;
    private final Handler handler=new Handler(Looper.getMainLooper());

    @Override public void onCreate(Bundle state){
        super.onCreate(state);
        LinearLayout root=new LinearLayout(this);root.setOrientation(LinearLayout.VERTICAL);root.setBackgroundColor(Color.WHITE);
        root.setOnApplyWindowInsetsListener((v,insets)->{
            if(Build.VERSION.SDK_INT>=30){android.graphics.Insets bars=insets.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout());v.setPadding(bars.left,bars.top,bars.right,bars.bottom);}
            else v.setPadding(insets.getSystemWindowInsetLeft(),insets.getSystemWindowInsetTop(),insets.getSystemWindowInsetRight(),insets.getSystemWindowInsetBottom());
            return insets;
        });
        LinearLayout top=new LinearLayout(this);top.setGravity(android.view.Gravity.CENTER_VERTICAL);top.setBackgroundColor(Color.rgb(18,67,49));
        Button back=control("‹",()->goBack());back.setContentDescription("Back");top.addView(back);
        TextView title=new TextView(this);title.setText("KPM");title.setTextSize(18);title.setTextColor(Color.WHITE);title.setTypeface(null,android.graphics.Typeface.BOLD);top.addView(title,new LinearLayout.LayoutParams(0,ViewGroup.LayoutParams.WRAP_CONTENT,1f));
        top.addView(control("Refresh",()->reload()));settingsButton=control("Settings",()->openSettings());settingsButton.setVisibility(android.view.View.GONE);top.addView(settingsButton);
        root.addView(top,new LinearLayout.LayoutParams(-1,-2));
        progress=new ProgressBar(this,null,android.R.attr.progressBarStyleHorizontal);progress.setMax(100);root.addView(progress,new LinearLayout.LayoutParams(-1,dp(3)));
        notice=new TextView(this);notice.setPadding(dp(12),dp(8),dp(12),dp(8));notice.setTextColor(Color.rgb(30,62,42));notice.setVisibility(android.view.View.GONE);root.addView(notice);
        web=new WebView(this);root.addView(web,new LinearLayout.LayoutParams(-1,0,1f));setContentView(root);
        WebSettings s=web.getSettings();s.setJavaScriptEnabled(true);s.setDomStorageEnabled(true);s.setAllowFileAccess(false);s.setAllowContentAccess(false);
        s.setAllowFileAccessFromFileURLs(false);s.setAllowUniversalAccessFromFileURLs(false);s.setMixedContentMode(WebSettings.MIXED_CONTENT_NEVER_ALLOW);
        s.setJavaScriptCanOpenWindowsAutomatically(false);s.setSupportMultipleWindows(false);s.setMediaPlaybackRequiresUserGesture(true);
        s.setCacheMode(WebSettings.LOAD_DEFAULT);s.setUseWideViewPort(true);s.setLoadWithOverviewMode(true);
        if(Build.VERSION.SDK_INT>=26)s.setSafeBrowsingEnabled(true);
        CookieManager.getInstance().setAcceptThirdPartyCookies(web,false);
        WebView.setWebContentsDebuggingEnabled(false);
        web.setWebViewClient(new WebViewClient(){
            @Override public boolean shouldOverrideUrlLoading(WebView v,WebResourceRequest req){
                if(!req.isForMainFrame())return !KpmMarketplacePolicy.isTrustedSite(req.getUrl().toString());
                return handleNavigation(req.getUrl().toString());
            }
            @SuppressWarnings("deprecation") @Override public boolean shouldOverrideUrlLoading(WebView v,String url){return handleNavigation(url);}
            @Override public void onPageStarted(WebView v,String url,android.graphics.Bitmap favicon){
                hideSettings();lastSessionCheck=-1;
                if(!KpmMarketplacePolicy.isTrustedSite(url)){v.stopLoading();show("This page cannot be opened inside KPM. Use Back or Refresh.");return;}
                show("");
            }
            @Override public void onReceivedSslError(WebView v,SslErrorHandler h,SslError err){h.cancel();show("Secure connection failed. Check your connection and tap Refresh.");}
            @Override public void onReceivedError(WebView v,WebResourceRequest req,WebResourceError err){if(req.isForMainFrame())show("Could not load the live KPM website. Tap Refresh to retry.");}
        });
        web.setWebChromeClient(new WebChromeClient(){
            @Override public void onProgressChanged(WebView view,int p){progress.setProgress(p);progress.setVisibility(p==100?android.view.View.GONE:android.view.View.VISIBLE);}
            @Override public boolean onShowFileChooser(WebView v,ValueCallback<Uri[]> callback,FileChooserParams params){
                if(!KpmMarketplacePolicy.isTrustedSite(v.getUrl())){callback.onReceiveValue(null);return true;}
                if(picker!=null)picker.onReceiveValue(null);picker=callback;
                try{startActivityForResult(params.createIntent(),PICK);}catch(Exception ex){picker.onReceiveValue(null);picker=null;show("No file picker is available.");}
                return true;
            }
            @Override public void onPermissionRequest(PermissionRequest request){runOnUiThread(()->askMedia(request));}
            @Override public void onPermissionRequestCanceled(PermissionRequest request){if(mediaRequest==request)mediaRequest=null;}
        });
        web.setDownloadListener((url,userAgent,contentDisposition,mime,len)->{
            if(!KpmMarketplacePolicy.isTrustedSite(web.getUrl()))return;
            if(KpmMarketplacePolicy.isTrustedBlob(url))readBlob(url,mime,contentDisposition);
            else if(KpmMarketplacePolicy.isExternalHttps(url))external(url,"Open this download in your browser?");
            else show("This download is not supported inside KPM.");
        });
        // No untrusted activity intent URLs, no restored remote page state.
        web.loadUrl(KpmMarketplacePolicy.MARKETPLACE_URL);
    }
    @Override protected void onResume(){
        super.onResume();resumed=true;handler.removeCallbacks(sessionWatch);handler.post(sessionWatch);
    }
    @Override protected void onPause(){resumed=false;handler.removeCallbacks(sessionWatch);super.onPause();}
    private void hideSettings(){sessionValidated=false;if(settingsButton!=null)settingsButton.setVisibility(android.view.View.GONE);}
    private void checkSessionVisibility(){
        if(!resumed||web==null||isFinishing())return;
        // The root storefront does not expose KPMAuth. No Settings or native
        // update check before the verified login inside a protected portal.
        String origin=web.getUrl();
        if(!KpmMarketplacePolicy.isAccountSurface(origin)){hideSettings();handler.postDelayed(sessionWatch,1500);return;}
        web.evaluateJavascript("Boolean(window.KPMAuth?.getUser?.()&&!document.getElementById('kpm-login-gate'))",raw->{
            if(!resumed||web==null)return;
            if(!"true".equals(raw)||!origin.equals(web.getUrl())){if(sessionValidated)lastSessionCheck=-1;hideSettings();}
            else{
                long now=android.os.SystemClock.elapsedRealtime();
                if(!sessionChecking&&(lastSessionCheck<0||now-lastSessionCheck>=60_000L)){
                    lastSessionCheck=now;sessionChecking=true;
                    verifySession(ok->{sessionChecking=false;if(!ok){hideSettings();return;}
                        sessionValidated=true;settingsButton.setVisibility(android.view.View.VISIBLE);
                        if(lastUpdateCheck<0||now-lastUpdateCheck>=15*60*1000L){
                            lastUpdateCheck=now;
                            new Thread(()->{boolean available=KpmUpdatePlugin.nativeUpdateAvailable(getApplicationContext());runOnUiThread(()->{if(sessionValidated&&!isFinishing())settingsButton.setText(available?"Settings • Update":"Settings");});},"kpm-settings-update-check").start();
                        }
                    });
                }
            }
            handler.postDelayed(sessionWatch,1500);
        });
    }
    // Use the existing website's authenticated /me request in its own origin.
    // Only a Boolean result leaves that WebView: no token, account details or
    // JavaScript object bridge is exposed to the native update service.
    private void verifySession(SessionCallback callback){
        if(web==null||!KpmMarketplacePolicy.isTrustedSite(web.getUrl())){callback.accept(false);return;}
        String origin=web.getUrl(),key="__kpmCheck_"+java.util.UUID.randomUUID().toString().replace("-","");
        String script="(()=>{const k="+JSONObject.quote(key)+";window[k]=null;(async()=>{const a=window.KPMAuth,u=a?.getUser?.();if(!u||document.getElementById('kpm-login-gate'))return false;const r=await a.request('/api/auth/account/me',{method:'GET',cache:'no-store'});if(!r.ok)return false;const j=await r.json(),v=a.getUser();return Boolean(j.user?.id===u.id&&j.user?.role===u.role&&v?.id===u.id&&v?.role===u.role&&!document.getElementById('kpm-login-gate'))})().then(x=>window[k]=x===true).catch(()=>window[k]=false)})()";
        web.evaluateJavascript(script,x->pollSession(origin,key,0,callback));
    }
    private void pollSession(String origin,String key,int n,SessionCallback callback){
        if(web==null||isFinishing()||!origin.equals(web.getUrl())||n>100){callback.accept(false);return;}
        web.evaluateJavascript("window["+JSONObject.quote(key)+"]??null",raw->{
            if(web==null||!origin.equals(web.getUrl())){callback.accept(false);return;}
            if(raw==null||"null".equals(raw)){handler.postDelayed(()->pollSession(origin,key,n+1,callback),150);return;}
            web.evaluateJavascript("delete window["+JSONObject.quote(key)+"]",null);callback.accept("true".equals(raw));
        });
    }
    private void openSettings(){
        if(!sessionValidated||settingsBusy)return;
        settingsBusy=true;verifySession(ok->{
            if(!ok){settingsBusy=false;hideSettings();show("Sign in again to open Settings.");return;}
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Settings • App update").setMessage("Checking the verified KPM release…")
                .setNegativeButton("Close",(d,w)->settingsBusy=false).setOnCancelListener(d->settingsBusy=false).setPositiveButton("Update Now",null).create();
            dialog.show();dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(false);
            new Thread(()->{
                JSONObject result=null;try{result=KpmUpdatePlugin.checkRelease(getApplicationContext(),KpmUpdatePlugin.installedInfo(getApplicationContext()));}catch(Exception ignored){}
                final JSONObject verified=result;
                runOnUiThread(()->{if(!dialog.isShowing()||isFinishing())return;
                    String message="No verified native update available. Website content stays live.";
                    try{if(verified!=null)message="Installed: "+verified.getJSONObject("installed").getString("versionName")+"\n"+verified.getString("message");}catch(Exception ignored){}
                    dialog.setMessage(message);
                    if(verified!=null&&"available".equals(verified.optString("state"))){
                        JSONObject meta=verified.optJSONObject("available");
                        if(meta!=null){dialog.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(true);dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v->{dialog.dismiss();beginUpdate(meta);});}
                    }
                });
            },"kpm-settings-release").start();
        });
    }
    // Updating restarts the WebView and may lose ephemeral cart/checkout state.
    // Never install on checkout/payment/order pages, or when an order request,
    // pending UPI locator or cart still exists. We do not copy or clear them.
    private void verifyIdleSession(SessionCallback callback){
        if(web==null||!KpmMarketplacePolicy.isIdleAccountSurface(web.getUrl())){callback.accept(false);return;}
        final String origin=web.getUrl();
        verifySession(ok->{
            if(!ok||web==null||!origin.equals(web.getUrl())){callback.accept(false);return;}
            String idleScript="(()=>{try{const cart=JSON.parse(sessionStorage.getItem('kpm-bag')||'[]');if(!Array.isArray(cart)||cart.length>0)return false;for(let i=0;i<sessionStorage.length;i++){const k=sessionStorage.key(i);if(k&&(k.startsWith('kpm-pending-')||k.startsWith('kpm-order-request-'))&&sessionStorage.getItem(k))return false}return true}catch{return false}})()";
            web.evaluateJavascript(idleScript,raw->callback.accept(web!=null&&origin.equals(web.getUrl())&&"true".equals(raw)));
        });
    }
    private void beginUpdate(JSONObject meta){
        verifyIdleSession(ok->{
            if(!ok){settingsBusy=false;show("Finish any pending order or cart, then return to your signed-in overview or Settings to update. Do not pay twice.");return;}
            if(Build.VERSION.SDK_INT>=26&&!getPackageManager().canRequestPackageInstalls()){
                settingsBusy=false;
                new AlertDialog.Builder(this).setTitle("Allow in-app Android updates?").setMessage("Android requires one-time permission to install KPM's signed updates. Return to Settings after allowing it.")
                    .setNegativeButton("Cancel",null).setPositiveButton("Android Settings",(d,w)->{try{startActivity(new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+KpmReleasePolicy.ID)));}catch(Exception e){show("Android update permission unavailable.");}}).show();return;
            }
            AlertDialog progressDialog=new AlertDialog.Builder(this).setTitle("Updating KPM").setMessage("Downloading and verifying the signed APK…").setCancelable(false).create();progressDialog.show();
            new Thread(()->{
                File apk=null;try{
                    String target=KpmReleasePolicy.url("marketplace-v"+meta.getString("versionName"),KpmReleasePolicy.APK);
                    apk=KpmUpdatePlugin.downloadVerified(getApplicationContext(),target,meta);final File approved=apk;
                    runOnUiThread(()->verifyIdleSession(stillSignedIn->{
                        progressDialog.dismiss();settingsBusy=false;
                        if(!stillSignedIn){approved.delete();show("Update deferred. Finish the current cart or order and return to your account.");return;}
                        try{
                            long installed=KpmReleasePolicy.integer(KpmUpdatePlugin.installedInfo(getApplicationContext()),"versionCode");
                            if(meta.getLong("versionCode")<=installed)throw new Exception();
                            Uri content=FileProvider.getUriForFile(this,KpmReleasePolicy.ID+".kpmupdates",approved);
                            startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(content,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                        }catch(Exception e){approved.delete();show("Android could not open this verified update.");}
                    }));
                }catch(Exception e){if(apk!=null)apk.delete();runOnUiThread(()->{progressDialog.dismiss();settingsBusy=false;show("Could not verify the update. Try again in Settings.");});}
            },"kpm-settings-download").start();
        });
    }
    private int dp(int v){return Math.round(v*getResources().getDisplayMetrics().density);}
    private Button control(String label,Runnable action){Button b=new Button(this);b.setText(label);b.setTextSize(12);b.setTextColor(Color.WHITE);b.setBackgroundColor(Color.TRANSPARENT);b.setMinWidth(0);b.setMinimumWidth(0);b.setPadding(dp(10),0,dp(10),0);b.setOnClickListener(v->action.run());return b;}
    private void show(String message){if(notice==null)return;notice.setText(message);notice.setVisibility(message.isEmpty()?android.view.View.GONE:android.view.View.VISIBLE);}
    private void goBack(){if(web!=null&&web.canGoBack())web.goBack();else finish();}
    @Override public void onBackPressed(){goBack();}
    private void reload(){if(web!=null){String u=web.getUrl();if(KpmMarketplacePolicy.isTrustedSite(u))web.reload();else web.loadUrl(KpmMarketplacePolicy.MARKETPLACE_URL);}}
    private boolean handleNavigation(String url){
        if(KpmMarketplacePolicy.isTrustedSite(url))return false;
        if(KpmMarketplacePolicy.isExternalHttps(url)||KpmMarketplacePolicy.isExternalAction(url)){external(url,"Open this external service?");return true;}
        show("Blocked an unsupported link.");return true;
    }
    private void external(String url,String title){
        if(isFinishing())return;
        Uri u=Uri.parse(url);
        new AlertDialog.Builder(this).setTitle(title).setMessage(KpmMarketplacePolicy.externalLabel(url))
            .setNegativeButton("Cancel",null).setPositiveButton("Open",(d,w)->{
                try{Intent i=new Intent(Intent.ACTION_VIEW,u);i.addCategory(Intent.CATEGORY_BROWSABLE);startActivity(Intent.createChooser(i,"Open with"));}
                catch(Exception err){show("No compatible app is installed.");}
            }).show();
    }
    private void askMedia(PermissionRequest request){
        if(mediaRequest!=null||!KpmMarketplacePolicy.isTrustedSite(web.getUrl())||!KpmMarketplacePolicy.isTrustedOrigin(request.getOrigin().toString())){request.deny();return;}
        List<String> permissions=new ArrayList<>();
        for(String r:request.getResources()){
            if(PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(r))permissions.add(Manifest.permission.RECORD_AUDIO);
            else if(PermissionRequest.RESOURCE_VIDEO_CAPTURE.equals(r))permissions.add(Manifest.permission.CAMERA);
            else {request.deny();return;}
        }
        if(permissions.isEmpty()){request.deny();return;}
        mediaRequest=request;
        new AlertDialog.Builder(this).setTitle("Allow KPM call media?").setMessage("Allow the website to use the requested microphone or camera for this session.")
            .setNegativeButton("Deny",(d,w)->denyMedia()).setOnCancelListener(d->denyMedia())
            .setPositiveButton("Allow",(d,w)->{
                List<String> missing=new ArrayList<>();for(String p:permissions)if(checkSelfPermission(p)!=PackageManager.PERMISSION_GRANTED)missing.add(p);
                if(!missing.isEmpty())requestPermissions(missing.toArray(new String[0]),MEDIA);else grantMedia();
            }).show();
    }
    private void denyMedia(){if(mediaRequest!=null){mediaRequest.deny();mediaRequest=null;}}
    private void grantMedia(){
        if(mediaRequest==null)return;
        PermissionRequest r=mediaRequest;mediaRequest=null;
        if(!KpmMarketplacePolicy.isTrustedSite(web.getUrl())||!KpmMarketplacePolicy.isTrustedOrigin(r.getOrigin().toString())){r.deny();return;}
        for(String p:r.getResources()){
            String permission=PermissionRequest.RESOURCE_AUDIO_CAPTURE.equals(p)?Manifest.permission.RECORD_AUDIO:Manifest.permission.CAMERA;
            if(checkSelfPermission(permission)!=PackageManager.PERMISSION_GRANTED){r.deny();return;}
        }r.grant(r.getResources());
    }
    @Override public void onRequestPermissionsResult(int code,String[] p,int[] results){super.onRequestPermissionsResult(code,p,results);if(code==MEDIA)grantMedia();}
    /** Blob invoices/receipts stay local. Poll a bounded result via evaluateJavascript;
     * no JavascriptInterface or credential-bearing native HTTP bridge is installed. */
    private void readBlob(String url,String mime,String disposition){
        if(readingBlob||pendingDownload!=null){show("Finish the current download first.");return;}
        final String origin=web.getUrl();readingBlob=true;
        final String key="__kpmNativeDownload_"+java.util.UUID.randomUUID().toString().replace("-","");
        String js="(()=>{const k="+JSONObject.quote(key)+",u="+JSONObject.quote(url)+";window[k]=null;fetch(u).then(async r=>{const b=await r.blob();if(b.size<1||b.size>"+MAX_BLOB+")throw Error('size');const rd=new FileReader();rd.onload=()=>{window[k]=String(rd.result).split(',')[1]};rd.onerror=()=>window[k]='!error';rd.readAsDataURL(b)}).catch(()=>window[k]='!error')})()";
        web.evaluateJavascript(js,ignored->pollBlob(origin,key,mime,disposition,0));
    }
    private void pollBlob(String origin,String key,String mime,String disposition,int n){
        if(web==null||!origin.equals(web.getUrl())||n>120){readingBlob=false;show("Download expired. Please try again.");return;}
        web.evaluateJavascript("window["+JSONObject.quote(key)+"]??null",raw->{
            if(raw==null||"null".equals(raw)){handler.postDelayed(()->pollBlob(origin,key,mime,disposition,n+1),150);return;}
            web.evaluateJavascript("delete window["+JSONObject.quote(key)+"]",null);readingBlob=false;
            try{
                if(!origin.equals(web.getUrl()))throw new Exception("navigation");
                Object o=new JSONTokener(raw).nextValue();if(!(o instanceof String)||((String)o).startsWith("!"))throw new Exception("blob");
                String encoded=(String)o;if(encoded.length()>(MAX_BLOB*4L/3L+8))throw new Exception("size");
                byte[] bytes=Base64.decode(encoded,Base64.DEFAULT);if(bytes.length<1||bytes.length>MAX_BLOB)throw new Exception("size");
                String type=KpmMarketplacePolicy.safeMime(mime),name=KpmMarketplacePolicy.safeFilename(android.webkit.URLUtil.guessFileName("download",disposition,type));
                pendingDownload=bytes;Intent save=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(type).putExtra(Intent.EXTRA_TITLE,name);startActivityForResult(save,SAVE);
            }catch(Exception e){pendingDownload=null;show("Unable to save this download. Try again.");}
        });
    }
    @Override protected void onActivityResult(int requestCode,int resultCode,Intent data){
        super.onActivityResult(requestCode,resultCode,data);
        if(requestCode==PICK&&picker!=null){
            Uri[] uris=WebChromeClient.FileChooserParams.parseResult(resultCode,data);
            if(uris!=null)for(Uri u:uris)if(u==null||!"content".equals(u.getScheme())){uris=null;break;}
            picker.onReceiveValue(uris);picker=null;
        }
        if(requestCode==SAVE){byte[] bytes=pendingDownload;pendingDownload=null;
            if(resultCode==RESULT_OK&&data!=null&&data.getData()!=null&&"content".equals(data.getData().getScheme())&&bytes!=null){
                try(OutputStream out=getContentResolver().openOutputStream(data.getData(),"w")){if(out==null)throw new Exception();out.write(bytes);show("Download saved.");}
                catch(Exception e){show("Unable to save file.");}
            }
        }
    }
    @Override protected void onDestroy(){handler.removeCallbacksAndMessages(null);denyMedia();if(picker!=null)picker.onReceiveValue(null);picker=null;pendingDownload=null;if(web!=null){web.stopLoading();if(web.getParent() instanceof ViewGroup)((ViewGroup)web.getParent()).removeView(web);web.destroy();web=null;}super.onDestroy();}
}
