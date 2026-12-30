from pathlib import Path
import shutil
root=Path(__file__).resolve().parents[1]
www=root/'www'
www.mkdir(exist_ok=True)
for n in ('index.html','shell.css'):
    shutil.copyfile(root/'android-shell'/n,www/n)
shutil.copytree(root/'app-update',www/'app-update',dirs_exist_ok=True)
