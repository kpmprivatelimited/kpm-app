from pathlib import Path
import shutil
root=Path(__file__).resolve().parents[1]
java=root/'android/app/src/main/java/com/kpm/coconut'
activity=java/'MainActivity.java'
if not activity.is_file(): raise SystemExit('Run npx cap add android first.')
s=activity.read_text()
if 'registerPlugin(KpmUpdatePlugin.class)' not in s:
    if 'public class MainActivity extends BridgeActivity {}' not in s:
        raise SystemExit('MainActivity differs from expected generated template; review before overlay.')
    s=s.replace('public class MainActivity extends BridgeActivity {}','''public class MainActivity extends BridgeActivity {
    @Override public void onCreate(android.os.Bundle savedInstanceState) {
        registerPlugin(KpmUpdatePlugin.class);
        super.onCreate(savedInstanceState);
    }
}''')
    activity.write_text(s)
for file in ('KpmUpdatePlugin.java','KpmReleasePolicy.java'):
    shutil.copyfile(root/'native/android'/file,java/file)
