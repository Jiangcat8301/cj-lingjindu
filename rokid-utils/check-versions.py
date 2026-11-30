#!/usr/bin/env python3
"""Checks that each app's app.json version matches the version shown on the
glasses (lib/version.js) and the version stated in AGENTS.md.

    python rokid-utils/check-versions.py
"""
import json
import re
import sys
from pathlib import Path

root = Path(__file__).resolve().parent.parent
rc = 0

for app_json in sorted(root.glob("*/app.json")):
    directory = app_json.parent
    version_file = directory / "lib" / "version.js"
    if not version_file.is_file():
        continue

    app_version = json.loads(app_json.read_text(encoding="utf-8"))["version"]
    match = re.search(r"VERSION\s*=\s*'([^']+)'", version_file.read_text(encoding="utf-8"))
    lib_version = match.group(1) if match else ""
    if app_version != lib_version:
        print(f"{directory.name}: app.json {app_version} != lib/version.js {lib_version}", file=sys.stderr)
        rc = 1

    agents_md = directory / "AGENTS.md"
    if agents_md.is_file():
        doc = re.search(r"^- \*\*Version\*\*: (.+)$", agents_md.read_text(encoding="utf-8"), re.M)
        if doc and doc.group(1) != app_version:
            print(f"{directory.name}: app.json {app_version} != AGENTS.md {doc.group(1)}", file=sys.stderr)
            rc = 1

    print(f"{directory.name}: {app_version}")

sys.exit(rc)
