#!/usr/bin/env bash
# Builds the Fenix 7X watch app. Requires the Connect IQ SDK on PATH (monkeyc), the fenix7x device
# definition (installed with the Connect IQ SDK Manager) and a developer key (CIQ_DEVELOPER_KEY=path/to/key.der).
set -euo pipefail
: "${CIQ_DEVELOPER_KEY:?set CIQ_DEVELOPER_KEY to your Connect IQ developer key (.der)}"
cd "$(dirname "$0")/../../watch/garmin"
mkdir -p build
monkeyc -f monkey.jungle -o build/NearSentry-fenix7x.prg -y "$CIQ_DEVELOPER_KEY" -d fenix7x -w
sha256sum build/NearSentry-fenix7x.prg
