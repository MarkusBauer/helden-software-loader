#!/usr/bin/env python3

import sys
import re
from datetime import datetime
import requests
from pathlib import Path


def parse_properties(txt: str) -> dict:
    properties = {}
    for line in txt.splitlines():
        if "=" in line and not line.startswith("#"):
            key, value = line.split("=", 1)
            properties[key.strip()] = value.strip()
    return properties


URL = "https://www.mk-bauer.de/helden-software/store.php"
CHANNEL = "customentryloader"

jar = Path("target") / "CustomEntryLoader.jar"
version = re.findall(r'<version>([0-9a-z.-]+)</version>', Path("pom.xml").read_text())[0]
jar_date = datetime.fromtimestamp(jar.stat().st_mtime).strftime("%d.%m.%Y")
text = f"Version {version} vom {jar_date}"
jar_bytes = jar.read_bytes()
token = parse_properties(Path("secret.properties").read_text())["PUBLISH_TOKEN"]

print(f"Uploading: {text!r} ...")
response = requests.post(URL, params={
    "action": "upload",
    "pw": CHANNEL,
    "token": token,
    "text": text
}, headers={"Content-Type": "application/octet-stream"}, data=jar_bytes)

if response.status_code == 200:
    print("Upload successful!")
    print(response.text)
else:
    print("Upload failed!")
    print(response.text)
    sys.exit(1)
