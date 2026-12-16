#!/usr/bin/env bash
# Publishes the demo's packages to the local Taxi Hub (spike branch of taxihub, see README).
#   scripts/seed-hub.sh [packages...]     default: weather-core nvidia-earth2-wind
set -euo pipefail
demo="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
hub_repo="${TAXIHUB_REPO:-$HOME/dev/taxihub-earth2-demo}"
packages="${*:-weather-core nvidia-earth2-wind}"
HUB_SEED_DIR="$demo/.hub-seed" HUB_SEED_FIXTURES_DIR="$demo/hub-packages" HUB_SEED_FIXTURES="$packages" \
   HUB_SEED_EMAIL="earth2-research@taxihub.local" \
   "$hub_repo/scripts/dev-seed.sh" "${HUB_URL:-http://localhost:18480}"
