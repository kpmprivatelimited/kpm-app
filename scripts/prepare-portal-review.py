"""Export reviewed source candidates to a separate audit directory; never to an app build."""
from pathlib import Path, PurePosixPath
import argparse, json, os, hashlib, subprocess
root=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser()
p.add_argument('--repo',required=True,help='Local complete KPM-design checkout, not remote URL')
p.add_argument('--out',help='Brand-new local directory outside app source; omitted for read-only tree verification')
a=p.parse_args(); lock=json.loads((root/'docs/portal-source-lock.json').read_text())
source=Path(a.repo).resolve()
env={**os.environ,'GIT_NO_LAZY_FETCH':'1'}
def git(*args):return subprocess.check_output(['git','-C',str(source),*args],env=env)
rev=lock['commit'];assert git('rev-parse',rev).decode().strip()==rev
tree={line.split('\t',1)[1]:line.split('\t',1)[0].split() for line in git('ls-tree','-r',rev).decode().splitlines()}
seen=set()
for entry in lock['files']:
 path=entry['path'];parts=PurePosixPath(path).parts
 if path in seen or '..' in parts or path.startswith('/') or not (path=='index.html' or path.startswith(('assets/','customer/'))):
  raise SystemExit('Unsafe locked source path')
 if tree.get(path)!=['100644','blob',entry['blob']]:raise SystemExit('Locked source mismatch: '+path)
 seen.add(path)
if not a.out:
 print(f'Exact source tree verified: {rev}; {len(seen)} review-only paths. No files exported.');raise SystemExit(0)
out=Path(a.out).resolve()
if out.exists() or out==root or root in out.parents or out in root.parents:raise SystemExit('Use a new, separate review directory outside app source and build.')
out.mkdir(parents=True)
inventory=[]
for entry in lock['files']:
 data=git('cat-file','blob',entry['blob'])
 if hashlib.sha1(f'blob {len(data)}\0'.encode()+data).hexdigest()!=entry['blob']:raise SystemExit('Blob integrity mismatch')
 dest=out/entry['path'];dest.parent.mkdir(parents=True,exist_ok=True);dest.write_bytes(data)
 inventory.append({'path':entry['path'],'sha256':hashlib.sha256(data).hexdigest(),'bytes':len(data)})
(out/'REVIEW-ONLY.json').write_text(json.dumps({'sourceCommit':rev,'productionApproved':False,'files':inventory},indent=2)+'\n')
print('Review-only source exported; do not execute or publish until security review.')
