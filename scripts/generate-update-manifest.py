"""Build-only manifest. It is NOT publication or an approval to release."""
from pathlib import Path
import argparse, hashlib, json, re, shutil, subprocess
p=argparse.ArgumentParser()
p.add_argument('--apk',required=True);p.add_argument('--aapt',required=True);p.add_argument('--apksigner',required=True);p.add_argument('--version-code',required=True,type=int);p.add_argument('--source-commit',required=True);p.add_argument('--out',required=True)
a=p.parse_args()
src=Path(a.apk)
if not src.is_file() or not 0<a.version_code<=2100000000 or not re.fullmatch(r'[0-9a-f]{40}',a.source_commit):raise SystemExit('Invalid build metadata')
verify=subprocess.check_output([a.apksigner,'verify','--verbose','--print-certs',str(src)],text=True)
signers=re.findall(r'^Signer #\d+ certificate SHA-256 digest:\s*([a-fA-F0-9]{64})\s*$',verify,re.M)
counts=re.findall(r'^Number of signers:\s*(\d+)\s*$',verify,re.M)
if len(signers)!=1 or counts!=['1']:
    raise SystemExit(f'Exactly one verified APK signer required (digest records={len(signers)}, signer count records={counts})')
if signers[0].lower()!='c2a9c776b614372455aa7f65a1f7a20267338fec1cc1e2773c3230d1b1a5a870':raise SystemExit('Unexpected permanent KPM signer')
badging=subprocess.check_output([a.aapt,'dump','badging',str(src)],text=True)
m=re.search(r"^package: name='([^']+)' versionCode='(\d+)' versionName='([^']+)'",badging,re.M)
if not m or m.group(1)!='com.kpm.marketplace' or int(m.group(2))!=a.version_code or m.group(3)!=f'1.0.{a.version_code}':raise SystemExit('APK package/version mismatch')
name='KPM-marketplace-release.apk';tag='marketplace-v'+m.group(3);out=Path(a.out);out.mkdir(parents=True,exist_ok=True)
if src.stat().st_size>500_000_000 or src.stat().st_size<=0:raise SystemExit('Invalid APK size')
shutil.copyfile(src,out/name)
with (out/name).open('rb') as f:digest=hashlib.file_digest(f,'sha256').hexdigest()
manifest=dict(schema=1,appId=m.group(1),channel='marketplace-apk',releaseTag=tag,versionCode=a.version_code,versionName=m.group(3),sourceCommit=a.source_commit,apkName=name,apkUrl=f'https://github.com/kpmprivatelimited/kpm-app/releases/download/{tag}/{name}',apkSize=(out/name).stat().st_size,apkSha256=digest,signingCertSha256=signers[0].lower())
(out/'kpm-marketplace-update.json').write_text(json.dumps(manifest,sort_keys=True,indent=2)+'\n')
print('Verified candidate artifact metadata generated; publication remains manual.')
