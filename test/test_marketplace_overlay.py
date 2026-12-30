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
  self.assertEqual(text.count('registerPlugin(KpmMarketplacePlugin.class);'),1)
  self.assertEqual(self.execute('prepare-android-update.py').returncode,0)
  self.assertEqual(self.activity.read_text(),text)
  self.assertEqual(self.manifest.read_text().count('android:name=".KpmMarketplaceActivity"'),1)
  self.assertIn('android:exported="false"',self.manifest.read_text())
  self.assertIn('android.permission.REQUEST_INSTALL_PACKAGES',self.manifest.read_text())
  self.assertIn('kpm-approved-update/',(self.root/'android/app/src/main/res/xml/kpm_update_paths.xml').read_text())
  for f in ['KpmUpdatePlugin.java','KpmReleasePolicy.java','KpmMarketplacePlugin.java','KpmMarketplacePolicy.java','KpmMarketplaceActivity.java','KpmUpdateFileProvider.java']:
   self.assertEqual((self.activity.parent/f).read_bytes(),(ROOT/'native/android'/f).read_bytes())
 def test_old_update_only_and_unexpected(self):
  self.assertEqual(self.execute('prepare-android-update.py').returncode,0)
  self.activity.write_text(self.activity.read_text().replace('        registerPlugin(KpmMarketplacePlugin.class);\n','        registerPlugin(KpmUpdatePlugin.class);\n').replace('        if (savedInstanceState == null) startActivity(new android.content.Intent(this, KpmMarketplaceActivity.class));\n',''))
  self.assertEqual(self.execute('prepare-android-update.py').returncode,0)
  self.assertIn('registerPlugin(KpmMarketplacePlugin.class)',self.activity.read_text())
  self.activity.write_text('public class MainActivity extends BridgeActivity { /* unknown */ }')
  self.assertNotEqual(self.execute('prepare-android-update.py').returncode,0)
  self.assertEqual(self.activity.read_text(),'public class MainActivity extends BridgeActivity { /* unknown */ }')
if __name__=='__main__': unittest.main()
