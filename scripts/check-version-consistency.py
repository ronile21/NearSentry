#!/usr/bin/env python3
"""Fails when version metadata disagrees (F-08). Run from anywhere; CI runs it first."""
import pathlib
import re
import sys

root = pathlib.Path(__file__).resolve().parent.parent
version = (root / "VERSION").read_text().strip()
m = re.fullmatch(r"(\d+)\.(\d+)\.(\d+)\.(\d+)", version)
if not m:
    sys.exit(f"VERSION '{version}' is not MAJOR.MINOR.PATCH.BUILD")
major, minor, patch, build = map(int, m.groups())
version_code = ((major * 100 + minor) * 100 + patch) * 100 + build

errors = []


def need(path, pattern, expected, what):
    text = (root / path).read_text()
    found = re.search(pattern, text, re.M)
    if not found:
        errors.append(f"{path}: cannot find {what}")
    elif found.group(1) != str(expected):
        errors.append(f"{path}: {what} is '{found.group(1)}', expected '{expected}'")


need("app/pubspec.yaml", r"^version:\s*(\S+)", f"{major}.{minor}.{patch}+{build}", "version")
need("app/lib/src/app_info.dart", r"version = '([^']+)'", version, "AppInfo.version")
need("app/android/app/build.gradle.kts", r'versionName = "([^"]+)"', version, "versionName")
need("app/android/app/build.gradle.kts", r"versionCode = (\d+)", version_code, "versionCode")
need("watch/garmin/source/NearSentryView.mc", r'"v([\d.]+)"', version, "watch version label")

record = root / "docs" / "05-versions" / f"v{version}.md"
if not record.exists():
    errors.append(f"missing version record {record.relative_to(root)}")

changelog = (root / "CHANGELOG.md").read_text()
if not re.search(rf"^## \[{re.escape(version)}\]", changelog, re.M):
    errors.append(f"CHANGELOG.md has no entry for {version}")

agents = (root / "AGENTS.md").read_text()
if f"`v{version}`" not in agents and "ADR-0008" not in agents:
    errors.append("AGENTS.md neither names the active version branch nor references ADR-0008")

for adr in (root / "docs" / "03-decisions").glob("ADR-*.md"):
    if not re.search(r"^- Status:", adr.read_text(), re.M):
        errors.append(f"{adr.name}: missing Status")

# Owner-approved forward plan. Identifiers 0.1.0.2..0.1.0.51 each appear exactly once and are never
# renumbered. 48 and 50 are rejected; REMOVED_BY_OWNER were removed on 2026-12-05 (only the owner's
# Garmin Fenix 7X and Samsung phone are in scope, ADR-0016). Everything else is approved.
REJECTED = {48, 50}
REMOVED_BY_OWNER = {22, 23, 24, 25, 26, 27, 28, 29, 30, 31, 37, 38, 49, 51}
plan = (root / "docs" / "05-versions" / "FORWARD_RELEASE_PLAN.md")
if plan.exists():
    rows = re.findall(r"^\| (0\.1\.0\.(\d+)) \| .*? \| (.*?) \|$", plan.read_text(), re.M)
    numbers = [int(n) for _, n, _ in rows]
    if numbers != list(range(2, 52)):
        errors.append("FORWARD_RELEASE_PLAN.md index must list 0.1.0.2..0.1.0.51 in order exactly once")
    for _, n, status in rows:
        number = int(n)
        expected = (
            "REJECTED" if number in REJECTED
            else "REMOVED" if number in REMOVED_BY_OWNER
            else "APPROVED"
        )
        if expected not in status:
            errors.append(f"FORWARD_RELEASE_PLAN.md: 0.1.0.{n} status '{status}' contradicts the owner decision ({expected})")
        spec = root / "docs" / "02-specifications" / "forward" / f"v0.1.0.{n}.md"
        if expected == "APPROVED" and not spec.exists():
            errors.append(f"missing forward specification {spec.name}")
        if expected != "APPROVED" and spec.exists():
            errors.append(f"{spec.name} must not exist: 0.1.0.{n} is {expected}")

if errors:
    print("Version/metadata consistency FAILED:")
    for e in errors:
        print(" -", e)
    sys.exit(1)
print(f"Version metadata consistent at {version} (versionCode {version_code})")
