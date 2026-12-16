#!/usr/bin/env bash
# Puts the demo back to before the install, ready to run again: reverts the desk's taxi.conf and
# restarts Luna (about 30 seconds). Orbital, Nebula and Taxi Hub keep running.
set -euo pipefail
source "$(dirname "${BASH_SOURCE[0]}")/env.sh"
reset_install
