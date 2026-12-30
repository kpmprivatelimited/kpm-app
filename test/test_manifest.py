"""Synthetic command fixtures test generator decisions, not APK cryptography."""
import hashlib,json,os,subprocess,sys,tempfile,unittest
from pathlib import Path
ROOT=Path(__file__).resolve().parents[1]
class Manifest(unittest.TestCase):
 def setUp(self):
  self.tmp=tempfile.TemporaryDirectory();self.d=Path(self.tmp.name)
  self.apk=self.d/'fixture.apk';self.apk.write_bytes(b'fictional data, not APK')
  self.signer=self.d/'apksigner';self.aapt=self.d/'aapt'
  self.signer.write_text('#!/bin/sh\nprintf "Number of signers: 1\\nSigner #1 certificate SHA-256 digest: '+('c2a9c776b614372455aa7f65a1f7a20267338fec1cc1e2773c3230d1b1a5a870')+'\\n"\n')
  self.aapt.write_text("#!/bin/sh\nprintf \"package: name='com.kpm.marketplace' versionCode='32' versionName='1.0.32'\\n\"\n")
  for p in [self.signer,self.aapt]:p.chmod(0o700)
 def tearDown(self):self.tmp.cleanup()
 def build(self):
  return subprocess.run([sys.executable,str(ROOT/'scripts/generate-update-manifest.py'),'--apk',str(self.apk),'--aapt',str(self.aapt),'--apksigner',str(self.signer),'--version-code','32','--source-commit','b'*40,'--out',str(self.d/'out')],capture_output=True)
 def test_candidate(self):
  self.assertEqual(self.build().returncode,0);m=json.loads((self.d/'out/kpm-marketplace-update.json').read_text())
  self.assertEqual(m['apkSha256'],hashlib.sha256(self.apk.read_bytes()).hexdigest()); self.assertEqual(m['signingCertSha256'],'c2a9c776b614372455aa7f65a1f7a20267338fec1cc1e2773c3230d1b1a5a870');self.assertEqual(m['versionCode'],32)
  self.assertEqual(m['apkUrl'],'https://github.com/kpmprivatelimited/kpm-app/releases/download/marketplace-v1.0.32/KPM-marketplace-release.apk')
 def test_refuse_bad_signature(self):
  self.signer.write_text('#!/bin/sh\nexit 1\n');self.assertNotEqual(self.build().returncode,0);self.assertFalse((self.d/'out').exists())
 def test_wrong_permanent_signer(self):
  self.signer.write_text('#!/bin/sh\nprintf "Number of signers: 1\\nSigner #1 certificate SHA-256 digest: '+('a'*64)+'\\n"\n');self.assertNotEqual(self.build().returncode,0)
 def test_bad_package(self):
  self.aapt.write_text("#!/bin/sh\nprintf \"package: name='other.app' versionCode='32' versionName='1.0.32'\\n\"\n");self.assertNotEqual(self.build().returncode,0)
 def test_bad_version(self):
  self.aapt.write_text("#!/bin/sh\nprintf \"package: name='com.kpm.marketplace' versionCode='31' versionName='1.0.31'\\n\"\n");self.assertNotEqual(self.build().returncode,0)
 def test_multiple_signers(self):
  self.signer.write_text('#!/bin/sh\nprintf "Number of signers: 1\\nSigner #1 certificate SHA-256 digest: '+('c2a9c776b614372455aa7f65a1f7a20267338fec1cc1e2773c3230d1b1a5a870')+'\\nSigner #2 certificate SHA-256 digest: '+('b'*64)+'\\n"\n');self.assertNotEqual(self.build().returncode,0)
if __name__=='__main__':unittest.main()
