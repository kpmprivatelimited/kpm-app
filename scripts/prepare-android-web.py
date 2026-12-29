from pathlib import Path
import shutil
root=Path(__file__).resolve().parents[1]
www=root/'www'
www.mkdir(exist_ok=True)
s=(root/'index.html').read_text()
if s.count('</head>')!=1 or s.count('</body>')!=1:raise SystemExit('Unexpected HTML structure.')
s=s.replace('</head>','<link rel="stylesheet" href="app-update/update.css"></head>').replace('</body>','<script src="app-update/update.js"></script></body>')
(www/'index.html').write_text(s)
shutil.copytree(root/'app-update',www/'app-update',dirs_exist_ok=True)
