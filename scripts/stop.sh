#!/usr/bin/env bash
# Stops Orbital, Luna and Nebula. Add --hub to stop Taxi Hub too.
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env.sh"
orbital_down
if [[ "${1:-}" == "--hub" ]]; then
   (cd "$TAXIHUB" && docker compose --env-file .env -f docker/compose.yaml -f docker/compose.seed.yaml down)
fi
