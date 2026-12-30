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
    private Button updateButton;
    private long lastUpdateCheck=-1;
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
        top.addView(control("Refresh",()->reload()));updateButton=control("App updates",()->finish());top.addView(updateButton);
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
        super.onResume();
        long now=android.os.SystemClock.elapsedRealtime();
        if(lastUpdateCheck<0||now-lastUpdateCheck>=15*60*1000L){
            lastUpdateCheck=now;
            new Thread(()->{
                boolean available=KpmUpdatePlugin.nativeUpdateAvailable(getApplicationContext());
                runOnUiThread(()->{if(!isFinishing()&&!isDestroyed()&&updateButton!=null)updateButton.setText(available?"Update available":"App updates");});
            },"kpm-native-update-badge").start();
        }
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
