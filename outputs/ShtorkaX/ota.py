"""Offline preparation and verification of the signed X release. No network or credentials."""
import argparse
import hashlib
import json
from pathlib import Path
import os
import re
import subprocess
import xml.etree.ElementTree as ET

APP = 'local.shtorkax'
CERT = '0acfc4f12d2aca340d9069df2e83f0e18a25f8af782429e74980c3d01e2745fe'
REPO = 'ANevazhno/notification-panel'
HERE = Path(__file__).resolve().parent


def require(ok, message):
    if not ok:
        raise ValueError(message)


def make(apk, notes, tag):
    root = ET.parse(HERE / 'AndroidManifest.xml').getroot()
    ns = '{http://schemas.android.com/apk/res/android}'
    name = root.attrib[ns+'versionName']
    code = int(root.attrib[ns+'versionCode'])
    require(root.attrib['package'] == APP and re.fullmatch(r'[0-9]{1,9}\.[0-9]{1,9}\.[0-9]{1,9}', name), 'Unexpected app or version')
    require(0 < code <= 2100000000 and (tag is None or tag == 'x-v'+name), 'Unexpected X tag or code')
    require(isinstance(notes,str) and notes.strip() and len(notes.encode('utf-16-le')) <= 20000, 'Invalid release notes')
    require(apk.name == f'ShtorkaX-{name}.apk' and not apk.is_symlink() and 0 < apk.stat().st_size <= 64*1024**2, 'Invalid APK file')
    from zipfile import ZipFile
    with ZipFile(apk) as archive:
        require(not any('x_private' in n for n in archive.namelist()), 'Private tablet APK is not eligible for publication')
    sdk = HERE.parents[1] / '.build-reference/sdk/build-tools/36.0.0/android-16'
    tools = Path(os.environ.get('BUILD_TOOLS', sdk))
    java = Path(os.environ.get('JAVA_HOME', HERE.parents[1] / '.build-reference/jdk/jdk-17.0.21+9')) / 'bin/java'
    signer = [tools/'apksigner'] if os.access(tools/'apksigner',os.X_OK) and os.environ.get('GITHUB_ACTIONS') else [java,'-jar',tools/'lib/apksigner.jar']
    sig = subprocess.check_output([*signer,'verify','--verbose','--print-certs',apk],text=True)
    lines = [line for line in sig.splitlines() if re.search(r'signer.*certificate sha-256 digest:',line,re.I)]
    digests = {re.sub('[^0-9a-fA-F]','',line.split()[-1]).lower() for line in lines}
    require(digests == {CERT}, 'Unexpected APK signer: '+str(digests))
    badging = subprocess.check_output([tools/'aapt2','dump','badging',apk], text=True)
    require(badging.startswith(f"package: name='{APP}' versionCode='{code}' versionName='{name}' "), 'APK metadata differs from X source')
    return dict(packageName=APP, versionName=name, versionCode=code, notes=notes,
                apkUrl=f'https://github.com/{REPO}/releases/download/x-v{name}/{apk.name}',
                sha256=hashlib.sha256(apk.read_bytes()).hexdigest())


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('apk',type=Path)
    parser.add_argument('manifest',type=Path)
    parser.add_argument('--tag')
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument('--notes',help='Generate a new manifest with these notes')
    mode.add_argument('--check',action='store_true',help='Compare existing manifest to signed artifact')
    args = parser.parse_args()
    def encoded(obj):
        return (json.dumps(obj,ensure_ascii=False,indent=2)+'\n').encode()
    if args.check:
        require(not args.manifest.is_symlink() and args.manifest.stat().st_size<=65536,'Invalid manifest file')
        data = args.manifest.read_bytes()
        meta = make(args.apk,json.loads(data)['notes'],args.tag)
        require(data==encoded(meta),'Manifest differs from signed X release')
    else:
        meta = make(args.apk,args.notes,args.tag)
        data = encoded(meta)
        require(len(data)<=65536,'Manifest too large')
        with args.manifest.open('xb') as f:
            f.write(data)
    print('Verified',APP,meta['versionName'],meta['versionCode'],meta['sha256'])


if __name__ == '__main__':
    main()
