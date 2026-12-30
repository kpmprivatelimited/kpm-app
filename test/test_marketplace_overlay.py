"""Offline fixture: exact Android local asset injection and generated activity overlays."""
import pathlib, shutil, subprocess, sys, tempfile, unittest
ROOT=pathlib.Path(__file__).resolve().parents[1]
class MarketplaceOverlay(unittest.TestCase):
 def setUp(self):
  self.tmp=tempfile.TemporaryDirectory(); self.root=pathlib.Path(self.tmp.name)
  for folder in ['scripts','native/android','app-update','android-shell','android/app/src/main/java/com/kpm/marketplace']:
   (self.root/folder).mkdir(parents=True,exist_ok=True)
  for f in ['prepare-android-web.py','prepare-android-update.py']:
   shutil.copyfile(ROOT/'scripts'/f,self.root/'scripts'/f)
  for f in ['KpmUpdatePlugin.java','KpmReleasePolicy.java','KpmMarketplacePlugin.java','KpmMarketplacePolicy.java','KpmMarketplaceActivity.java','KpmUpdateFileProvider.java']:
   shutil.copyfile(ROOT/'native/android'/f,self.root/'native/android'/f)
  for f in ['update.js','update.css','live-shell.js']:
   shutil.copyfile(ROOT/'app-update'/f,self.root/'app-update'/f)
  self.manifest=self.root/'android/app/src/main/AndroidManifest.xml'; self.manifest.write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android"><application></application></manifest>')
  self.activity=self.root/'android/app/src/main/java/com/kpm/marketplace/MainActivity.java'
  self.activity.write_text('package com.kpm.marketplace;\nimport com.getcapacitor.BridgeActivity;\npublic class MainActivity extends BridgeActivity {}\n')
  for f in ['index.html','shell.css']: shutil.copyfile(ROOT/'android-shell'/f,self.root/'android-shell'/f)
  self.index=b'<!doctype html><html><head><title>Preserve old UI</title></head><body><main>Existing app</main></body></html>'
  (self.root/'index.html').write_bytes(self.index)
 def tearDown(self): self.tmp.cleanup()
 def execute(self,script): return subprocess.run([sys.executable,str(self.root/'scripts'/script)],capture_output=True)
 def test_web_overlay_only(self):
  self.assertEqual(self.execute('prepare-android-web.py').returncode,0)
  output=(self.root/'www/index.html').read_bytes()
  self.assertEqual(output,(ROOT/'android-shell/index.html').read_bytes())
  self.assertNotIn(b'Existing app',output)
  self.assertEqual((self.root/'index.html').read_bytes(),self.index)
  self.assertEqual((self.root/'www/shell.css').read_bytes(),(ROOT/'android-shell/shell.css').read_bytes())
  for f in ['update.js','update.css','live-shell.js']:
   self.assertEqual((self.root/'www/app-update'/f).read_bytes(),(ROOT/'app-update'/f).read_bytes())
 def test_idempotent_activity_overlay(self):
  self.assertEqual(self.execute('prepare-android-update.py').returncode,0)
  text=self.activity.read_text()
  self.assertEqual(text.count('registerPlugin(KpmUpdatePlugin.class);'),0)
  self.assertEqual(text.count('registerPlugin(KpmMarketplacePlugin.class);'),0)
  self.assertIn('extends android.app.Activity',text)
  self.assertIn('new android.content.Intent(this, KpmMarketplaceActivity.class)',text)
  self.assertIn('FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP',text)
  self.assertIn('startActivity(marketplace);\n        finish();',text)
  self.assertNotIn('savedInstanceState == null',text)
  self.assertNotIn('BridgeActivity',text)
  self.assertEqual(self.execute('prepare-android-update.py').returncode,0)
  self.assertEqual(self.activity.read_text(),text)
  self.assertEqual(self.manifest.read_text().count('android:name=".KpmMarketplaceActivity"'),1)
  self.assertIn('android:exported="false"',self.manifest.read_text())
  self.assertIn('android.permission.REQUEST_INSTALL_PACKAGES',self.manifest.read_text())
  self.assertIn('kpm-approved-update/',(self.root/'android/app/src/main/res/xml/kpm_update_paths.xml').read_text())
  for f in ['KpmUpdatePlugin.java','KpmReleasePolicy.java','KpmMarketplacePlugin.java','KpmMarketplacePolicy.java','KpmMarketplaceActivity.java','KpmUpdateFileProvider.java']:
   self.assertEqual((self.activity.parent/f).read_bytes(),(ROOT/'native/android'/f).read_bytes())
 def test_native_launcher_finishes_and_ignores_restored_state(self):
  self.assertEqual(self.execute('prepare-android-update.py').returncode,0)
  fixtures={
   'android/os/Bundle.java':'package android.os; public class Bundle {}',
   'android/content/Intent.java':('package android.content; public class Intent { public static final int FLAG_ACTIVITY_CLEAR_TOP=1, FLAG_ACTIVITY_SINGLE_TOP=2; public final Class<?> target; public int flags; public Intent(android.app.Activity source,Class<?> target){this.target=target;} public Intent addFlags(int mask){flags|=mask;return this;} }'),
   'android/app/Activity.java':('package android.app; public class Activity { public android.content.Intent launch; public boolean finished, created; public void onCreate(android.os.Bundle state){created=true;} public void startActivity(android.content.Intent intent){if(!created||finished||launch!=null)throw new AssertionError();launch=intent;} public void finish(){if(launch==null)throw new AssertionError();finished=true;} }'),
   'com/kpm/marketplace/KpmMarketplaceActivity.java':'package com.kpm.marketplace; public class KpmMarketplaceActivity extends android.app.Activity {}',
   'com/kpm/marketplace/LauncherTest.java':('package com.kpm.marketplace; public class LauncherTest { public static void main(String[] args){for(android.os.Bundle state:new android.os.Bundle[]{null,new android.os.Bundle()}){MainActivity a=new MainActivity();a.onCreate(state);if(!a.finished||a.launch.target!=KpmMarketplaceActivity.class||a.launch.flags!=3)throw new AssertionError();}System.out.println("Direct launcher opens only private Marketplace and finishes for cold/recreated launch.");} }')}
  folder=self.root/'mock';sources=[str(self.activity)]
  for name,source in fixtures.items():
   p=folder/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(source);sources.append(str(p))
  classes=self.root/'classes';build=subprocess.run(['java','-m','jdk.compiler/com.sun.tools.javac.Main','-d',str(classes),*sources],capture_output=True,text=True)
  self.assertEqual(build.returncode,0,build.stderr)
  run=subprocess.run(['java','-cp',str(classes),'com.kpm.marketplace.LauncherTest'],capture_output=True,text=True)
  self.assertEqual(run.returncode,0,run.stderr);print(run.stdout.strip())
 def test_old_update_only_and_unexpected(self):
  self.assertEqual(self.execute('prepare-android-update.py').returncode,0)
  old='public class MainActivity extends BridgeActivity {\n    @Override public void onCreate(android.os.Bundle savedInstanceState) {\n        registerPlugin(KpmUpdatePlugin.class);\n        super.onCreate(savedInstanceState);\n    }\n}'
  self.activity.write_text(old)
  self.assertEqual(self.execute('prepare-android-update.py').returncode,0)
  self.assertIn('finish();',self.activity.read_text())
  self.assertNotIn('registerPlugin',self.activity.read_text())
  self.activity.write_text('public class MainActivity extends BridgeActivity { /* unknown */ }')
  self.assertNotEqual(self.execute('prepare-android-update.py').returncode,0)
  self.assertEqual(self.activity.read_text(),'public class MainActivity extends BridgeActivity { /* unknown */ }')
if __name__=='__main__': unittest.main()
