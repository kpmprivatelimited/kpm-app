package com.kpm.marketplace;

import android.content.Intent;
import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;
import androidx.core.content.FileProvider;
import java.io.File;
import java.io.FileOutputStream;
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

/** Fixed Marketplace channel; only verified same-signer APKs reach the Android installer. */
@CapacitorPlugin(name = "KpmUpdate")
public class KpmUpdatePlugin extends Plugin {
    private static final long TTL=120_000L;
    private String updateUrl=null;
    private JSONObject updateMetadata=null;
    private boolean downloading=false;
    private long updateDeadline=0;
    private boolean checking=false;

    @SuppressWarnings("deprecation")
    static JSONObject installedInfo(Context context) throws Exception {
        PackageManager pm=context.getPackageManager();
        PackageInfo p=pm.getPackageInfo(context.getPackageName(),Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES);
        require(ID.equals(p.packageName),"Unsupported application.");
        long code=Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;
        require(code>0&&code<=2100000000L&&p.versionName!=null,"Installed version unavailable.");
        Signature[] cert=Build.VERSION.SDK_INT>=28?(p.signingInfo==null?null:p.signingInfo.getApkContentsSigners()):p.signatures;
        require(cert!=null&&cert.length==1,"Unsupported application signing configuration.");
        String installer=Build.VERSION.SDK_INT>=30?pm.getInstallSourceInfo(p.packageName).getInstallingPackageName():pm.getInstallerPackageName(p.packageName);
        // Reject direct APK updates for Google Play-managed installations.
        String channel="com.android.vending".equals(installer)?"play":CHANNEL;
        require(EXPECTED_SIGNER.equals(sha(cert[0].toByteArray())),"Unexpected installed signing identity.");
        return new JSONObject().put("appId",p.packageName).put("versionCode",code).put("versionName",p.versionName).put("signingCertSha256",sha(cert[0].toByteArray())).put("channel",channel);
    }
    private JSONObject info() throws Exception {return installedInfo(getContext());}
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
    static synchronized JSONObject checkRelease(Context context,JSONObject installed) throws Exception {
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
        long previous=context.getSharedPreferences("kpm-update-metadata",0).getLong("highestVerifiedCode",0);
        JSONObject verified=validate(installed,release,bytes,previous);
        if("available".equals(str(verified,"state"))){
            long code=integer(verified.getJSONObject("available"),"versionCode");
            context.getSharedPreferences("kpm-update-metadata",0).edit().putLong("highestVerifiedCode",code).apply();
        }
        return verified;
    }
    static boolean nativeUpdateAvailable(Context context) {
        try{return "available".equals(str(checkRelease(context,installedInfo(context)),"state"));}catch(Exception e){return false;}
    }
    private JSONObject fetchUpdate(JSONObject installed) throws Exception {
        JSONObject verified=checkRelease(getContext(),installed);
        if("available".equals(str(verified,"state"))){
            JSONObject available=verified.getJSONObject("available");
            String tag="marketplace-v"+str(available,"versionName");
            synchronized(this){updateUrl=url(tag,APK);updateMetadata=available;updateDeadline=SystemClock.elapsedRealtime()+TTL;}
        }
        return verified;
    }
    @PluginMethod public void check(PluginCall call){
        synchronized(this){if(checking||downloading){call.reject("Update already running.");return;}checking=true;updateUrl=null;updateMetadata=null;updateDeadline=0;}
        new Thread(()->{
            JSONObject installed=null;
            try {installed=info();call.resolve(new JSObject(fetchUpdate(installed).toString()));}
            catch(Refused e){try{call.resolve(new JSObject(result(installed,"unverified",e.getMessage()).toString()));}catch(Exception ignored){call.reject("Release verification failed.");}}
            catch(Exception e){try{call.resolve(new JSObject(result(installed,"retry","Could not verify the update. Check your connection and try again.").toString()));}catch(Exception ignored){call.reject("Could not check for updates.");}}
            finally{synchronized(this){checking=false;}}
        },"kpm-release-check").start();
    }
    static File downloadVerified(Context context,String target,JSONObject meta) throws Exception {
        long expected=integer(meta,"apkSize");String hash=str(meta,"apkSha256");
        require(expected>0&&expected<=500_000_000&&validHash(hash),"Invalid APK metadata.");
        File dir=new File(context.getCacheDir(),"kpm-approved-update");
        require(dir.isDirectory()||dir.mkdirs(),"Update storage unavailable.");
        File apk=File.createTempFile("kpm-update-",".apk",dir);
        boolean accepted=false;
        try{
            URL u=new URL(target);
            for(int i=0;i<3;i++){
                safeUrl(u,i==0?"github.com":"release-assets.githubusercontent.com");
                HttpsURLConnection c=(HttpsURLConnection)u.openConnection();
                try{
                    c.setInstanceFollowRedirects(false);c.setConnectTimeout(15000);c.setReadTimeout(20000);
                    c.setRequestProperty("Accept","application/octet-stream");
                    c.setRequestProperty("User-Agent","KPM-Android-Update/1");
                    int status=c.getResponseCode();
                    if(status==301||status==302||status==303||status==307||status==308){
                        String loc=c.getHeaderField("Location");require(loc!=null,"Missing APK redirect.");u=new URL(u,loc);continue;
                    }
                    require(status==200,"Update download unavailable.");
                    long reported=c.getContentLengthLong();require(reported<0||reported==expected,"APK length mismatch.");
                    MessageDigest digest=MessageDigest.getInstance("SHA-256");long n=0;
                    try(InputStream in=c.getInputStream();FileOutputStream out=new FileOutputStream(apk)){
                        byte[] buf=new byte[32768];int count;while((count=in.read(buf))!=-1){n+=count;require(n<=expected,"APK exceeds verified size.");digest.update(buf,0,count);out.write(buf,0,count);}
                        out.getFD().sync();
                    }
                    StringBuilder got=new StringBuilder();for(byte b:digest.digest())got.append(String.format(Locale.ROOT,"%02x",b&0xff));
                    require(n==expected&&hash.equals(got.toString()),"APK SHA-256 mismatch.");
                    verifyArchive(context,apk,meta);accepted=true;return apk;
                }finally{c.disconnect();}
            }
            throw new Refused("Too many update redirects.");
        }finally{if(!accepted)apk.delete();}
    }

    @SuppressWarnings("deprecation")
    private static void verifyArchive(Context context,File apk,JSONObject meta) throws Exception {
        PackageManager pm=context.getPackageManager();
        PackageInfo a=pm.getPackageArchiveInfo(apk.getAbsolutePath(),Build.VERSION.SDK_INT>=28?PackageManager.GET_SIGNING_CERTIFICATES:PackageManager.GET_SIGNATURES);
        require(a!=null&&ID.equals(a.packageName),"Wrong application in update.");
        long version=Build.VERSION.SDK_INT>=28?a.getLongVersionCode():a.versionCode;
        require(version==integer(meta,"versionCode")&&str(meta,"versionName").equals(a.versionName)&&version>integer(installedInfo(context),"versionCode"),"Invalid update version.");
        Signature[] cert=Build.VERSION.SDK_INT>=28?(a.signingInfo==null?null:a.signingInfo.getApkContentsSigners()):a.signatures;
        require(cert!=null&&cert.length==1&&EXPECTED_SIGNER.equals(sha(cert[0].toByteArray())),"APK signing certificate mismatch.");
    }

    @PluginMethod public void openVerifiedUpdate(PluginCall call){
        final String target;final JSONObject meta;
        synchronized(this){
            if(checking||downloading||updateUrl==null||updateMetadata==null||SystemClock.elapsedRealtime()>updateDeadline){call.reject("Check for updates again before installing.");return;}
            target=updateUrl;meta=updateMetadata;updateUrl=null;updateMetadata=null;updateDeadline=0;downloading=true;
        }
        new Thread(()->{
            File apk=null;
            try{
                require(CHANNEL.equals(str(info(),"channel")),"APK update not available for this channel.");
                if(Build.VERSION.SDK_INT>=26&&!getContext().getPackageManager().canRequestPackageInstalls()){
                    synchronized(this){downloading=false;}
                    getActivity().runOnUiThread(()->{
                        try{Intent settings=new Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,Uri.parse("package:"+ID));getActivity().startActivity(settings);call.resolve(new JSObject().put("state","permission"));}
                        catch(Exception e){call.reject("Android update permission is unavailable.");}
                    });return;
                }
                apk=downloadVerified(getContext(),target,meta);
                final File approved=apk;
                getActivity().runOnUiThread(()->{
                    try{
                        require(CHANNEL.equals(str(info(),"channel"))&&integer(meta,"versionCode")>integer(info(),"versionCode"),"Update no longer applicable.");
                        Uri content=FileProvider.getUriForFile(getContext(),ID+".kpmupdates",approved);
                        Intent installer=new Intent(Intent.ACTION_VIEW).setDataAndType(content,"application/vnd.android.package-archive").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        getActivity().startActivity(installer);call.resolve(new JSObject().put("state","installer"));
                    }catch(Exception e){approved.delete();call.reject("Android installer could not be opened.");}
                    finally{synchronized(this){downloading=false;}}
                });
            }catch(Exception e){if(apk!=null)apk.delete();synchronized(this){downloading=false;}call.reject("Could not verify or install this update. Check again.");}
        },"kpm-approved-apk-download").start();
    }
}
