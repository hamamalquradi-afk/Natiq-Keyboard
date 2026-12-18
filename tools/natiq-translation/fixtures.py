# SPDX-License-Identifier: GPL-3.0-only
"""Only used to prepare the disposable instrumentation APK, never the host APK."""
from pathlib import Path
import json,hashlib,subprocess
for row in json.loads(Path('tools/natiq-translation/records.json').read_text()):
    if row['version']!='2.2':continue
    out=Path('app/src/androidTest/assets/local-test')/row['name']
    out.parent.mkdir(parents=True,exist_ok=True)
    url='https://firefox-settings-attachments.cdn.mozilla.net/'+row['location']
    subprocess.run(['curl','--fail','--silent','--show-error','--retry','3','--max-time','180',url,'-o',out],check=True)
    assert out.stat().st_size==row['size'] and hashlib.sha256(out.read_bytes()).hexdigest()==row['hash']
