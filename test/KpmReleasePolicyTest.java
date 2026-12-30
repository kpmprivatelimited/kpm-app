package com.kpm.marketplace;
import org.json.JSONObject;
import org.json.JSONArray;
import java.nio.charset.StandardCharsets;
import static com.kpm.marketplace.KpmReleasePolicy.*;

public class KpmReleasePolicyTest {
  static final String A=EXPECTED_SIGNER, B="b".repeat(64);
  static int n=0;
  static JSONObject installed(int code) throws Exception { return new JSONObject().put("appId",ID).put("channel",CHANNEL).put("versionCode",code).put("versionName","1.0."+code).put("signingCertSha256",A); }
  static JSONObject manifest(int code) throws Exception {
    String v="1.0."+code,tag="marketplace-v"+v;
    return new JSONObject().put("schema",1).put("appId",ID).put("channel",CHANNEL).put("releaseTag",tag).put("versionCode",code).put("versionName",v).put("sourceCommit","c".repeat(40)).put("apkName",APK).put("apkUrl",url(tag,APK)).put("apkSize",1024).put("apkSha256",B).put("signingCertSha256",A);
  }
  static byte[] bytes(JSONObject m){return m.toString().getBytes(StandardCharsets.UTF_8);}
  static JSONObject asset(String file,String tag,String digest,long size) throws Exception {return new JSONObject().put("name",file).put("state","uploaded").put("browser_download_url",url(tag,file)).put("digest","sha256:"+digest).put("size",size);}
  static JSONObject release(JSONObject m) throws Exception {
    String tag=m.getString("releaseTag");byte[] b=bytes(m);
    return new JSONObject().put("immutable",true).put("draft",false).put("prerelease",false).put("tag_name",tag).put("html_url","https://github.com/"+REPO+"/releases/tag/"+tag).put("assets",new JSONArray().put(asset(MANIFEST,tag,sha(b),b.length)).put(asset(APK,tag,B,1024)));
  }
  interface Work{void run() throws Exception;}
  static void denied(String label,Work work) throws Exception {try{work.run();}catch(Exception expected){n++;return;}throw new AssertionError("accepted "+label);}
  static void check(boolean ok,String label){if(!ok)throw new AssertionError(label);n++;}
  public static void main(String[] args)throws Exception{
    JSONObject m=manifest(3),r=release(m),i=installed(2);
    check(validate(i,r,bytes(m),0).getString("state").equals("available"),"available");
    check(validate(installed(3),r,bytes(m),0).getString("state").equals("current"),"current");
    denied("downgrade",()->validate(installed(4),r,bytes(m),0));
    denied("high-water downgrade",()->validate(i,r,bytes(m),4));
    denied("same installed older than highest observed",()->validate(installed(3),r,bytes(m),4));
    for(String k:new String[]{"immutable","draft","prerelease"})denied(k,()->validate(i,new JSONObject(r.toString()).put(k,!r.getBoolean(k)),bytes(m),0));
    denied("malformed bool",()->validate(i,new JSONObject(r.toString()).put("immutable","true"),bytes(m),0));
    denied("wrong repo",()->validate(i,new JSONObject(r.toString()).put("html_url","https://evil.test"),bytes(m),0));
    denied("bad tag",()->validate(i,new JSONObject(r.toString()).put("tag_name","v3/../bad"),bytes(m),0));
    denied("missing assets",()->validate(i,new JSONObject(r.toString()).put("assets",new JSONArray()),bytes(m),0));
    denied("manifest bytes mismatch",()->validate(i,r,bytes(manifest(4)),0));
    for(String k:new String[]{"appId","channel","signingCertSha256","sourceCommit","apkSha256","apkName","apkUrl","versionName"})denied(k,()->{JSONObject bad=new JSONObject(m.toString()).put(k,"malicious");validate(i,release(bad),bytes(bad),0);});
    denied("versionCode string",()->{JSONObject bad=new JSONObject(m.toString()).put("versionCode","3");validate(i,release(bad),bytes(bad),0);});
    denied("versionCode fractional",()->{JSONObject bad=new JSONObject(m.toString()).put("versionCode",3.7);validate(i,release(bad),bytes(bad),0);});
    denied("versionCode mismatch",()->{JSONObject bad=new JSONObject(m.toString()).put("versionCode",5);validate(i,release(bad),bytes(bad),0);});
    denied("wrong schema",()->{JSONObject bad=new JSONObject(m.toString()).put("schema",2);validate(i,release(bad),bytes(bad),0);});
    denied("wrong APK size",()->{JSONObject bad=new JSONObject(m.toString()).put("apkSize",1025);validate(i,release(bad),bytes(bad),0);});
    denied("conflicting installed version",()->validate(installed(3).put("versionName","different"),r,bytes(m),0));
    denied("duplicate APK",()->{JSONObject bad=new JSONObject(r.toString());bad.getJSONArray("assets").put(bad.getJSONArray("assets").getJSONObject(1));validate(i,bad,bytes(m),0);});
    for(String k:new String[]{"digest","browser_download_url","state"})denied("metadata "+k,()->{JSONObject bad=new JSONObject(r.toString());bad.getJSONArray("assets").getJSONObject(1).put(k,"unverified");validate(i,bad,bytes(m),0);});
    JSONObject legacy=new JSONObject().put("tag_name","v99.0.1").put("draft",false).put("prerelease",false).put("immutable",false);
    JSONObject newer=release(manifest(9)),older=release(manifest(3));
    JSONObject draft=release(manifest(20)).put("draft",true),preview=release(manifest(21)).put("prerelease",true);
    check(marketplaceRelease(new JSONArray().put(legacy).put(older).put(draft).put(newer).put(preview)).getString("tag_name").equals("marketplace-v1.0.9"),"highest channel regardless of other release");
    denied("legacy only",()->marketplaceRelease(new JSONArray().put(legacy)));
    denied("highest mutable",()->marketplaceRelease(new JSONArray().put(older).put(new JSONObject(newer.toString()).put("immutable",false))));
    denied("highest missing assets",()->marketplaceRelease(new JSONArray().put(older).put(new JSONObject(newer.toString()).put("assets",new JSONArray()))));
    denied("duplicate highest",()->marketplaceRelease(new JSONArray().put(newer).put(newer)));
    denied("invalid Marketplace tag",()->marketplaceRelease(new JSONArray().put(older).put(new JSONObject(newer.toString()).put("tag_name","marketplace-v1.0.0009"))));
    System.out.println(n+" Java release-policy assertions passed.");
  }
}
