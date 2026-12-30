package com.kpm.marketplace;

import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import com.getcapacitor.JSObject;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Locale;
import javax.net.ssl.HttpsURLConnection;
import org.json.JSONArray;
import org.json.JSONObject;
import static com.kpm.marketplace.KpmReleasePolicy.*;

/** Fixed, read-only GitHub APK channel. No arbitrary URL or installer permission. */
@CapacitorPlugin(name = "KpmUpdate")
public class KpmUpdatePlugin extends Plugin {
    private static final long TTL=120_000L;
    private String updateUrl=null;
    private long updateDeadline=0;
    private boolean checking=false;

    @SuppressWarnings("deprecation")
    private JSONObject info() throws Exception {
        PackageManager pm=getContext().getPackageManager();
        PackageInfo p=pm.getPackageInfo(getContext().getPackageName(),Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES);
        require(ID.equals(p.packageName),"Unsupported application.");
        long code=Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;
        require(code>0&&code<=2100000000L&&p.versionName!=null,"Installed version unavailable.");
        Signature[] cert=Build.VERSION.SDK_INT>=28?p.signingInfo.getApkContentsSigners():p.signatures;
        require(cert!=null&&cert.length==1,"Unsupported application signing configuration.");
        String installer=Build.VERSION.SDK_INT>=30?pm.getInstallSourceInfo(p.packageName).getInstallingPackageName():pm.getInstallerPackageName(p.packageName);
        // Reject direct APK updates for Google Play-managed installations.
        String channel="com.android.vending".equals(installer)?"play":CHANNEL;
        require(EXPECTED_SIGNER.equals(sha(cert[0].toByteArray())),"Unexpected installed signing identity.");
        return new JSONObject().put("appId",p.packageName).put("versionCode",code).put("versionName",p.versionName).put("signingCertSha256",sha(cert[0].toByteArray())).put("channel",channel);
    }
    @PluginMethod public void installed(PluginCall call){
        try {call.resolve(new JSObject(info().toString()));}catch(Exception e){call.reject("Installed build information unavailable.");}
    }
    private static void safeUrl(URL u,String host) throws Refused {
        require("https".equals(u.getProtocol())&&host.equals(u.getHost())&&u.getUserInfo()==null&&(u.getPort()==-1||u.getPort()==443)&&u.getRef()==null,"Untrusted update host.");
    }
    private static byte[] read(URL u,boolean manifest,int max) throws Exception {
        for(int i=0;i<3;i++){
            if(!manifest)safeUrl(u,"api.github.com");
            else if(i==0)safeUrl(u,"github.com");
            else safeUrl(u,"release-assets.githubusercontent.com");
            HttpsURLConnection c=(HttpsURLConnection)u.openConnection();
            try {
                c.setInstanceFollowRedirects(false);c.setConnectTimeout(8000);c.setReadTimeout(8000);
                c.setRequestProperty("Accept",manifest?"application/octet-stream":"application/vnd.github+json");
                c.setRequestProperty("User-Agent","KPM-Android-Update/1");
                c.setRequestProperty("Cache-Control","no-cache");
                int status=c.getResponseCode();
                if(manifest&&(status==301||status==302||status==303||status==307||status==308)){
                    String loc=c.getHeaderField("Location");require(loc!=null,"Missing redirect.");u=new URL(u,loc);continue;
                }
                if(status==404&&!manifest)throw new Refused("No verified update has been published.");
                if(status!=200)throw new IOException("Update service unavailable.");
                require(c.getContentLengthLong()<=max,"Update metadata too large.");
                ByteArrayOutputStream out=new ByteArrayOutputStream();
                try(InputStream in=c.getInputStream()){byte[] buf=new byte[4096];int n;while((n=in.read(buf))!=-1){require(out.size()+n<=max,"Update metadata too large.");out.write(buf,0,n);}}
                return out.toByteArray();
            } finally {c.disconnect();}
        }
        throw new Refused("Too many update redirects.");
    }
    private JSONObject fetchUpdate(JSONObject installed) throws Exception {
        if(!CHANNEL.equals(str(installed,"channel")))return result(installed,"unsupported","Use Google Play for this installation. No direct APK updates.");
        JSONArray releases=new JSONArray();boolean complete=false;
        for(int page=1;page<=5;page++){
            JSONArray batch=new JSONArray(new String(read(new URL(RELEASES+page),false,2_000_000),StandardCharsets.UTF_8));
            require(batch.length()<=30,"Unexpected release page size.");
            for(int i=0;i<batch.length();i++)releases.put(batch.getJSONObject(i));
            if(batch.length()<30){complete=true;break;}
        }
        require(complete,"Marketplace release listing too large; try again after release review.");
        JSONObject release=marketplaceRelease(releases);
        String tag=str(release,"tag_name");
        byte[] bytes=read(new URL(url(tag,MANIFEST)),true,16384);
        long previous=getContext().getSharedPreferences("kpm-update-metadata",0).getLong("highestVerifiedCode",0);
        JSONObject verified=validate(installed,release,bytes,previous);
        if("available".equals(str(verified,"state"))){
            long code=integer(verified.getJSONObject("available"),"versionCode");
            getContext().getSharedPreferences("kpm-update-metadata",0).edit().putLong("highestVerifiedCode",code).apply();
            synchronized(this){updateUrl=url(tag,APK);updateDeadline=SystemClock.elapsedRealtime()+TTL;}
        }
        return verified;
    }
    @PluginMethod public void check(PluginCall call){
        synchronized(this){if(checking){call.reject("Update check already running.");return;}checking=true;updateUrl=null;updateDeadline=0;}
        new Thread(()->{
            JSONObject installed=null;
            try {installed=info();call.resolve(new JSObject(fetchUpdate(installed).toString()));}
            catch(Refused e){try{call.resolve(new JSObject(result(installed,"unverified",e.getMessage()).toString()));}catch(Exception ignored){call.reject("Release verification failed.");}}
            catch(Exception e){try{call.resolve(new JSObject(result(installed,"retry","Could not verify the update. Check your connection and try again.").toString()));}catch(Exception ignored){call.reject("Could not check for updates.");}}
            finally{synchronized(this){checking=false;}}
        },"kpm-release-check").start();
    }
    @PluginMethod public void openVerifiedUpdate(PluginCall call){
        final String target;
        synchronized(this){
            if(checking||updateUrl==null||SystemClock.elapsedRealtime()>updateDeadline){call.reject("Check for updates again before downloading.");return;}
            target=updateUrl;updateUrl=null;updateDeadline=0;
        }
        try {require(CHANNEL.equals(str(info(),"channel")),"APK update not available for this channel.");getActivity().runOnUiThread(()->{
            try{
                Intent intent=new Intent(Intent.ACTION_VIEW,Uri.parse(target));intent.addCategory(Intent.CATEGORY_BROWSABLE);
                getActivity().startActivity(intent);call.resolve();
            }catch(Exception e){call.reject("No browser is available.");}
        });}catch(Exception e){call.reject("Update channel unavailable.");}
    }
}
