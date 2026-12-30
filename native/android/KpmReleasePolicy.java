package com.kpm.marketplace;
import java.security.MessageDigest;
import java.util.Locale;
import java.nio.charset.StandardCharsets;
import org.json.JSONArray;
import org.json.JSONObject;
/** Deterministic release policy: separately testable on JVM with synthetic fixtures. */
final class KpmReleasePolicy {
    static final String ID="com.kpm.marketplace", CHANNEL="marketplace-apk";
    static final String REPO="kpmprivatelimited/kpm-app";
    static final String RELEASES="https://api.github.com/repos/"+REPO+"/releases?per_page=30&page=";
    static final String MANIFEST="kpm-marketplace-update.json", APK="KPM-marketplace-release.apk";
    static final String EXPECTED_SIGNER="c2a9c776b614372455aa7f65a1f7a20267338fec1cc1e2773c3230d1b1a5a870";
    static class Refused extends Exception { Refused(String s){super(s);} }
    static void require(boolean ok, String msg) throws Refused { if(!ok)throw new Refused(msg); }
    static String sha(byte[] b) throws Exception {
        StringBuilder s=new StringBuilder();
        for(byte x:MessageDigest.getInstance("SHA-256").digest(b))s.append(String.format(Locale.ROOT,"%02x",x&0xff));
        return s.toString();
    }
    static boolean validHash(String v){return v.matches("[0-9a-f]{64}");}
    static String str(JSONObject o,String k) throws Exception { Object v=o.get(k); require(v instanceof String,"Invalid manifest field.");return (String)v; }
    static long integer(JSONObject o,String k) throws Exception {
        Object v=o.get(k);require(v instanceof Integer||v instanceof Long,"Invalid integer field.");return ((Number)v).longValue();
    }
    static boolean flag(JSONObject o,String k,boolean value) {return o.opt(k) instanceof Boolean && o.optBoolean(k)==value;}
    static String url(String tag,String file){return "https://github.com/"+REPO+"/releases/download/"+tag+"/"+file;}
    static JSONObject asset(JSONArray assets,String file,String tag) throws Exception {
        JSONObject found=null;
        for(int i=0;i<assets.length();i++){JSONObject o=assets.getJSONObject(i);if(file.equals(o.optString("name"))){require(found==null,"Duplicate release asset.");found=o;}}
        require(found!=null,"No verified update manifest or APK published.");
        require("uploaded".equals(str(found,"state"))&&url(tag,file).equals(str(found,"browser_download_url")),"Untrusted release asset.");
        String digest=str(found,"digest");require(digest.startsWith("sha256:")&&validHash(digest.substring(7))&&integer(found,"size")>0,"Release digest unavailable.");
        return found;
    }
    static JSONObject result(JSONObject installed,String state,String message) throws Exception {
        return new JSONObject().put("installed",installed).put("state",state).put("message",message);
    }

    /** Repository-wide latest may be Windows/legacy. Choose only the highest
     * stable Marketplace channel, then validate its immutable assets. */
    static JSONObject marketplaceRelease(JSONArray releases) throws Exception {
        long highest=0;JSONObject chosen=null;
        for(int i=0;i<releases.length();i++){
            JSONObject r=releases.getJSONObject(i);String tag=r.optString("tag_name");
            if(!tag.startsWith("marketplace-v"))continue;
            if(flag(r,"draft",true)||flag(r,"prerelease",true))continue;
            require(flag(r,"draft",false)&&flag(r,"prerelease",false),"Untrusted Marketplace release status.");
            require(tag.matches("marketplace-v1\\.0\\.[1-9][0-9]{0,9}"),"Invalid Marketplace release tag.");
            long code=Long.parseLong(tag.substring("marketplace-v1.0.".length()));
            require(code<=2100000000L,"Invalid Marketplace version.");
            require(code!=highest,"Duplicate Marketplace release version.");
            if(code>highest){highest=code;chosen=r;}
        }
        require(chosen!=null,"No verified Marketplace update has been published.");
        select(chosen); // refuses highest mutable, wrong-origin, or missing assets; no downgrade fallback.
        return chosen;
    }

    static JSONObject[] select(JSONObject release) throws Exception {
        require(flag(release,"immutable",true)&&flag(release,"draft",false)&&flag(release,"prerelease",false),"No immutable stable update published.");
        String tag=str(release,"tag_name");require(tag.matches("marketplace-v[0-9]+\\.[0-9]+\\.[0-9]+"),"Invalid release tag.");
        require(("https://github.com/"+REPO+"/releases/tag/"+tag).equals(str(release,"html_url")),"Untrusted release.");
        JSONArray assets=release.getJSONArray("assets");
        JSONObject meta=asset(assets,MANIFEST,tag),apk=asset(assets,APK,tag);

        return new JSONObject[]{meta,apk};
    }
    static JSONObject validate(JSONObject installed, JSONObject release, byte[] bytes, long previous) throws Exception {
        JSONObject[] selected=select(release);JSONObject meta=selected[0],apk=selected[1];String tag=str(release,"tag_name");
        require(bytes.length==integer(meta,"size")&&("sha256:"+sha(bytes)).equals(str(meta,"digest")),"Manifest integrity mismatch.");
        JSONObject m=new JSONObject(new String(bytes,StandardCharsets.UTF_8));
        require(integer(m,"schema")==1&&ID.equals(str(m,"appId"))&&CHANNEL.equals(str(m,"channel"))&&tag.equals(str(m,"releaseTag")),"Unsupported update manifest.");
        long code=integer(m,"versionCode"),size=integer(m,"apkSize");
        String version=str(m,"versionName"),hash=str(m,"apkSha256"),cert=str(m,"signingCertSha256");
        require(code>0&&code<=2100000000L&&version.matches("[0-9]+\\.[0-9]+\\.[0-9]+")&&tag.equals("marketplace-v"+version)&&version.equals("1.0."+code),"Invalid release version.");
        require(str(m,"sourceCommit").matches("[0-9a-f]{40}"),"Invalid source revision.");
        require(APK.equals(str(m,"apkName"))&&url(tag,APK).equals(str(m,"apkUrl"))&&validHash(hash)&&validHash(cert)&&size>0&&size<=500_000_000&&size==integer(apk,"size")&&("sha256:"+hash).equals(str(apk,"digest")),"APK metadata mismatch.");
        require(EXPECTED_SIGNER.equals(cert)&&cert.equals(str(installed,"signingCertSha256")),"Release signing certificate does not match this installed build.");
        require(code>=previous,"Older release metadata blocked.");
        if(code<integer(installed,"versionCode"))throw new Refused("Published release is older than installed build; downgrade blocked.");
        if(code==integer(installed,"versionCode")){
            require(version.equals(str(installed,"versionName")),"Conflicting version metadata.");
            return result(installed,"current","This verified release is already installed.");
        }

        return result(installed,"available","A newer verified release listing is available. Android checks the downloaded APK signature during installation.")
              .put("available",new JSONObject().put("versionCode",code).put("versionName",version).put("apkSha256",hash).put("apkSize",size));
    }
}
