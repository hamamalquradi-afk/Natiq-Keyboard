#!/usr/bin/env python3
import hashlib
import json
import sys
from zipfile import ZipFile

report = json.load(open(sys.argv[2], encoding="utf-8"))
with ZipFile(sys.argv[1]) as apk:
    for expected in report["assets"]:
        data = apk.read("assets/dicts/" + expected["file"])
        assert len(data) == expected["bytes"]
        assert hashlib.sha256(data).hexdigest() == expected["sha256"]
        assert data[:6] == bytes.fromhex("9bc13afe00ca")
        print(expected["locale"], expected["usable"], expected["bytes"], expected["sha256"])
