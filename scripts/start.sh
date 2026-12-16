#!/usr/bin/env bash
# Starts Taxi Hub (Docker), publishes the demo packages, and starts Orbital + Luna + Nebula.
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env.sh"
hub_up
"$DEMO/scripts/seed-hub.sh"
cp "$DEMO/scripts/pristine/taxi.conf" "$DEMO/workspace/energy-desk/taxi.conf"
rm -rf "$STATE/orbital_data/copilot/agents/ask-workspaces"
orbital_up
