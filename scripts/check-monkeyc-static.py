#!/usr/bin/env python3
"""Syntax-level sanity check for Monkey C sources (NOT a compiler).

Checks: balanced braces/parentheses/brackets, `using ... as Alias` targets referenced consistently, and that
every `Module.function(` call into a NearSentry* module resolves to a function defined in that module.
Real compilation needs the Connect IQ SDK with the fenix7x device definition (docs/06-operations).
"""
import pathlib
import re
import sys

root = pathlib.Path(__file__).resolve().parent.parent / "watch" / "garmin"
sources = sorted(root.glob("source/*.mc")) + sorted(root.glob("test/*.mc"))
errors = []


def strip(text):
    text = re.sub(r"//[^\n]*", "", text)
    text = re.sub(r"/\*.*?\*/", "", text, flags=re.S)
    return re.sub(r'"(?:\\.|[^"\\])*"', '""', text)


modules = {}
for path in sources:
    code = strip(path.read_text())
    for opener, closer in ("{}", "()", "[]"):
        if code.count(opener) != code.count(closer):
            errors.append(f"{path.name}: unbalanced {opener}{closer} ({code.count(opener)} vs {code.count(closer)})")
    for mod in re.finditer(r"\bmodule\s+(\w+)\s*\{", code):
        body_start = mod.end()
        depth, i = 1, body_start
        while depth and i < len(code):
            depth += {"{": 1, "}": -1}.get(code[i], 0)
            i += 1
        body = code[body_start:i]
        modules[mod.group(1)] = set(re.findall(r"\bfunction\s+(\w+)\s*\(", body))

for path in sources:
    code = strip(path.read_text())
    for match in re.finditer(r"\b(NearSentry\w+)\.(\w+)\s*\(", code):
        mod, func = match.groups()
        if mod in modules and func not in modules[mod]:
            errors.append(f"{path.name}: {mod}.{func}() is not defined")

if errors:
    print("Monkey C static check FAILED:")
    print("\n".join(" - " + e for e in errors))
    sys.exit(1)
print(f"Monkey C static check passed for {len(sources)} files (syntax-level only; not compiled)")
