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
if s.count(both)==1:
    pass
elif s.count(update_only)==1:
    activity.write_text(s.replace(update_only,both))
elif s.count(base)==1:
    activity.write_text(s.replace(base,both))
else:
    raise SystemExit('MainActivity differs from reviewed generated template; review before overlay.')
for file in ('KpmUpdatePlugin.java','KpmReleasePolicy.java','KpmMarketplacePlugin.java','KpmMarketplacePolicy.java'):
    shutil.copyfile(root/'native/android'/file,java/file)

# Generated Android build dependency, narrow browser tab interface only.
gradle=root/'android/app/build.gradle'
if gradle.is_file():
    text=gradle.read_text(); marker='dependencies {'
    line='    implementation "androidx.browser:browser:1.8.0"'
    if line not in text:
        if text.count(marker)!=1:raise SystemExit('Review generated dependency block')
        gradle.write_text(text.replace(marker,marker+'\n'+line,1))
