#!/usr/bin/env python3
"""Coverage floor for the testable decision logic (docs/04-testing/TEST_STRATEGY.md).

Reads the JaCoCo XML from `createDebugUnitTestCoverageReport` and fails when the line coverage
of any listed file is below its floor. Platform adapters bound to the Garmin SDK or to
interactive UI are intentionally not listed; see the strategy document.
"""
import pathlib
import sys
import xml.etree.ElementTree as ET

FLOORS = {
    "ProtectionCoordinator.kt": 0.90,
    "NativeProtectionEngine.kt": 0.90,
    "WatchProtocol.kt": 0.90,
    "DeadlineTimer.kt": 0.90,
    "SentryRepository.kt": 0.90,
}

root = pathlib.Path(__file__).resolve().parent.parent
report = root / "app" / "build" / "sentry" / "reports" / "coverage" / "test" / "debug" / "report.xml"
if not report.exists():
    sys.exit(f"coverage report not found: {report} (run :sentry:createDebugUnitTestCoverageReport)")

tree = ET.parse(report).getroot()
seen, failures = {}, []
for sf in tree.iter("sourcefile"):
    name = sf.get("name")
    if name not in FLOORS:
        continue
    for counter in sf.findall("counter"):
        if counter.get("type") == "LINE":
            missed, covered = int(counter.get("missed")), int(counter.get("covered"))
            seen[name] = covered / (missed + covered)
for name, floor in FLOORS.items():
    value = seen.get(name)
    status = "MISSING" if value is None else f"{value:.1%}"
    print(f"{name:32} {status:>8}  (floor {floor:.0%})")
    if value is None or value < floor:
        failures.append(name)
if failures:
    sys.exit("coverage below floor: " + ", ".join(failures))
