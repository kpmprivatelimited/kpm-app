from pathlib import Path
import shutil
root=Path(__file__).resolve().parents[1]
java=root/'android/app/src/main/java/com/kpm/marketplace'
activity=java/'MainActivity.java'
if not activity.is_file(): raise SystemExit('Run npx cap add android first.')
s=activity.read_text()
base='public class MainActivity extends BridgeActivity {}'
update_only="""public class MainActivity extends BridgeActivity {
    @Override public void onCreate(android.os.Bundle savedInstanceState) {
        registerPlugin(KpmUpdatePlugin.class);
        super.onCreate(savedInstanceState);
    }
}"""
both=update_only.replace('        registerPlugin(KpmUpdatePlugin.class);','        registerPlugin(KpmUpdatePlugin.class);\n        registerPlugin(KpmMarketplacePlugin.class);')
previous=both.replace('        registerPlugin(KpmUpdatePlugin.class);\n','').replace('        super.onCreate(savedInstanceState);','        super.onCreate(savedInstanceState);\n        if (savedInstanceState == null) startActivity(new android.content.Intent(this, KpmMarketplaceActivity.class));')
# A launcher trampoline only: do not initialize a local Capacitor WebView or
# keep a welcome page in the Back stack. The private activity owns live UI.
final="""public class MainActivity extends android.app.Activity {
    @Override public void onCreate(android.os.Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        android.content.Intent marketplace = new android.content.Intent(this, KpmMarketplaceActivity.class);
        marketplace.addFlags(android.content.Intent.FLAG_ACTIVITY_CLEAR_TOP | android.content.Intent.FLAG_ACTIVITY_SINGLE_TOP);
        startActivity(marketplace);
        finish();
    }
}"""
if s.count(final)==1: pass
else:
    for old in (previous,both,update_only,base):
        if s.count(old)==1:
            activity.write_text(s.replace(old,final).replace('import com.getcapacitor.BridgeActivity;\n',''))
            break
    else: raise SystemExit('MainActivity differs from reviewed generated template; review before overlay.')
for file in ('KpmUpdatePlugin.java','KpmReleasePolicy.java','KpmMarketplacePlugin.java','KpmMarketplacePolicy.java','KpmMarketplaceActivity.java','KpmUpdateFileProvider.java'):
    shutil.copyfile(root/'native/android'/file,java/file)
manifest=root/'android/app/src/main/AndroidManifest.xml'
if not manifest.is_file(): raise SystemExit('Android manifest is required.')
xml=manifest.read_text()
application='''        <activity android:name=".KpmMarketplaceActivity" android:exported="false" android:theme="@android:style/Theme.Material.Light.NoActionBar" />
        <provider android:name=".KpmUpdateFileProvider" android:authorities="${applicationId}.kpmupdates" android:exported="false" android:grantUriPermissions="true">
            <meta-data android:name="android.support.FILE_PROVIDER_PATHS" android:resource="@xml/kpm_update_paths" />
        </provider>
'''
if 'android:name=".KpmMarketplaceActivity"' not in xml:
    if xml.count('</application>')!=1:raise SystemExit('Review generated manifest application')
    xml=xml.replace('</application>',application+'    </application>',1)
for permission in ('android.permission.RECORD_AUDIO','android.permission.CAMERA','android.permission.REQUEST_INSTALL_PACKAGES'):
    if f'android:name="{permission}"' not in xml:
        if xml.count('</manifest>')!=1:raise SystemExit('Review generated manifest permissions')
        xml=xml.replace('</manifest>',f'    <uses-permission android:name="{permission}" />\n</manifest>',1)
# Optional call camera/mic do not exclude devices without hardware.
for feature in ('android.hardware.camera','android.hardware.microphone'):
    if f'android:name="{feature}"' not in xml:
        xml=xml.replace('</manifest>',f'    <uses-feature android:name="{feature}" android:required="false" />\n</manifest>',1)
if 'android:usesCleartextTraffic=' in xml:
    if 'android:usesCleartextTraffic="false"' not in xml:raise SystemExit('Unexpected cleartext permission')
else:
    xml=xml.replace('<application','<application android:usesCleartextTraffic="false"',1)
manifest.write_text(xml)
resource=root/'android/app/src/main/res/xml/kpm_update_paths.xml'
resource.parent.mkdir(parents=True,exist_ok=True)
resource.write_text('<paths xmlns:android="http://schemas.android.com/apk/res/android"><cache-path name="approved_update" path="kpm-approved-update/" /></paths>\n')
