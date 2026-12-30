"""Compile the actual Marketplace bridge against minimal mocked Android/Capacitor API surfaces; not device/SDK certification."""
import pathlib, subprocess, tempfile, unittest
ROOT=pathlib.Path(__file__).resolve().parents[1]
FILES={
"androidx/browser/customtabs/CustomTabsIntent.java": """package androidx.browser.customtabs; import android.app.Activity; import android.content.Intent; import android.net.Uri; public class CustomTabsIntent { public static class Builder { public Builder setShowTitle(boolean x){return this;} public CustomTabsIntent build(){return new CustomTabsIntent();} } public void launchUrl(Activity a,Uri u){a.startActivity(new Intent(Intent.ACTION_VIEW,u).addCategory(Intent.CATEGORY_BROWSABLE));} }""",
"android/net/Uri.java":'''package android.net; public class Uri { public final String value; private Uri(String x){value=x;} public static Uri parse(String x){return new Uri(x);} }''',
"android/content/Intent.java":'''package android.content; import android.net.Uri; public class Intent { public static final String ACTION_VIEW="android.intent.action.VIEW",CATEGORY_BROWSABLE="android.intent.category.BROWSABLE"; public final String action; public final Uri uri; public String category; public boolean chooser; public Intent(String action,Uri uri){this.action=action;this.uri=uri;} public Intent addCategory(String x){category=x;return this;} public static Intent createChooser(Intent i,CharSequence name){i.chooser=true;return i;} }''',
"android/app/Activity.java":'''package android.app; import android.content.Intent; public class Activity { public boolean finishing,destroyed,fail; public Intent opened; public boolean isFinishing(){return finishing;} public boolean isDestroyed(){return destroyed;} public void runOnUiThread(Runnable r){r.run();} public void startActivity(Intent i){if(fail)throw new RuntimeException("no activity");opened=i;} }''',
"android/webkit/WebView.java":'''package android.webkit; public class WebView { public String url="https://localhost/"; public String getUrl(){return url;} }''',
"com/getcapacitor/Bridge.java":'''package com.getcapacitor; import android.webkit.WebView; public class Bridge { public WebView view=new WebView(); public WebView getWebView(){return view;} }''',
"com/getcapacitor/Plugin.java":'''package com.getcapacitor; import android.app.Activity; public class Plugin { public Activity activity=new Activity(); public Bridge bridge=new Bridge(); public Activity getActivity(){return activity;} public Bridge getBridge(){return bridge;} }''',
"com/getcapacitor/PluginCall.java":'''package com.getcapacitor; public class PluginCall { public Args data; public boolean done,rejected; public static class Args { int n; Args(int n){this.n=n;} public int length(){return n;} } public PluginCall(int n){data=new Args(n);} public Args getData(){return data;} public void resolve(){done=true;} public void reject(String message){rejected=true;} }''',
"com/getcapacitor/PluginMethod.java":'''package com.getcapacitor; public @interface PluginMethod {}''',
"com/getcapacitor/annotation/CapacitorPlugin.java":'''package com.getcapacitor.annotation; public @interface CapacitorPlugin { String name(); }''',
"com/kpm/marketplace/MockMarketplaceNative.java":'''package com.kpm.marketplace;
import com.getcapacitor.PluginCall;
import android.content.Intent;
public final class MockMarketplaceNative {
  private static int n=0;
  static void expect(boolean x){if(!x)throw new AssertionError("native fixture");n++;}
  static void rejected(KpmMarketplacePlugin plugin,int argCount){PluginCall c=new PluginCall(argCount);plugin.openMarketplace(c);expect(c.rejected&&!c.done&&plugin.activity.opened==null);}
  public static void main(String[] args){
    KpmMarketplacePlugin p=new KpmMarketplacePlugin();PluginCall c=new PluginCall(0);p.openMarketplace(c);
    expect(c.done&&!c.rejected);expect(!p.activity.opened.chooser);
    expect("https://kpmprivatelimited.github.io/KPM-design/?shopping=1".equals(p.activity.opened.uri.value));
    expect(Intent.ACTION_VIEW.equals(p.activity.opened.action));expect(Intent.CATEGORY_BROWSABLE.equals(p.activity.opened.category));
    p.activity.opened=null;rejected(p,1);rejected(p,2);
    p.bridge.view.url="https://evil.test/";rejected(p,0);
    p.bridge.view.url="https://localhost/index.html?url=https://evil.test";rejected(p,0);
    p.bridge.view.url="https://localhost/index.html#account";p.activity.finishing=true;rejected(p,0);
    p.activity.finishing=false;p.activity.destroyed=true;rejected(p,0);
    p.activity.destroyed=false;p.activity.fail=true;rejected(p,0);
    p.activity.fail=false;p.bridge=null;rejected(p,0);
    System.out.println(n+" mocked native Marketplace launch/rejection assertions passed.");
  }
}'''}
class NativeMarketplace(unittest.TestCase):
 def test_actual_native_source_with_mock_platform(self):
  with tempfile.TemporaryDirectory() as folder:
   p=pathlib.Path(folder);files=[]
   for name,txt in FILES.items():
    f=p/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(txt);files.append(str(f))
   files.extend(str(ROOT/'native/android'/f) for f in ['KpmMarketplacePlugin.java','KpmMarketplacePolicy.java'])
   build=subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-d',str(p/'class'),*files],capture_output=True,text=True)
   self.assertEqual(build.returncode,0,build.stderr)
   run=subprocess.run(['java','-cp',str(p/'class'),'com.kpm.marketplace.MockMarketplaceNative'],capture_output=True,text=True)
   self.assertEqual(run.returncode,0,run.stderr);print(run.stdout.strip())
if __name__=='__main__':unittest.main()
