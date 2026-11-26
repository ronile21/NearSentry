#!/usr/bin/env python3
"""NFR-005 / ADR-0003: the MVP is local-first. Fail if any manifest requests network access."""
import pathlib
import sys

root = pathlib.Path(__file__).resolve().parent.parent
forbidden = ("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE")
bad = []
for manifest in list(root.glob("app/android/**/AndroidManifest.xml")) + list(
    root.glob("native/android/**/AndroidManifest.xml")
):
    if "/build/" in str(manifest):
        continue
    text = manifest.read_text()
    bad += [f"{manifest.relative_to(root)}: {p}" for p in forbidden if p in text]
# Debug/profile manifests created by Flutter tooling add INTERNET for hot reload; they must not exist
# in release sources. Release is what ADR-0003 constrains.
if bad:
    print("Network permission found in a source manifest:")
    print("\n".join(" -" + b for b in bad))
    sys.exit(1)
print("No network permissions in source manifests")
