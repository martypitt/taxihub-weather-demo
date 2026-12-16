# Shared settings for the demo scripts.
DEMO="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
VYNE="${VYNE_REPO:-$HOME/dev/vyne/.claude/worktrees/taxi-hub-nvidia-demo-99c591}"
COPILOT="${COPILOT_REPO:-$HOME/dev/copilot-earth2-demo}"
TAXIHUB="${TAXIHUB_REPO:-$HOME/dev/taxihub-earth2-demo}"
COPILOT_KEYS="${COPILOT_KEYS:-$HOME/dev/workspaces/copilot/copilot/copilot-service/src/main/resources/api-keys.properties}"
export COPILOT_LICENSE_PUBLIC_KEY_PATH="${COPILOT_LICENSE_PUBLIC_KEY_PATH:-$HOME/dev/license-manager/src/test/resources/test-license-key_pub.der}"
STACK=earth2
STATE="$HOME/.local/state/orbital-dev/$STACK"

hub_up() {
   (cd "$TAXIHUB" && docker compose --env-file .env -f docker/compose.yaml -f docker/compose.seed.yaml up -d)
}

orbital_up() {
   "$VYNE/tools/dev-stack/orbital-dev" up --name "$STACK" --data "$DEMO/orbital_data" \
      --port 9522 --db-port 25522 --nebula-port 8599 \
      --copilot-service local --copilot-repo "$COPILOT" --copilot-port 9528 --copilot-keys "$COPILOT_KEYS" \
      --keep-db --detach
   echo "Waiting for Orbital and Luna..."
   for _ in $(seq 1 60); do
      if [[ "$(curl -s -o /dev/null -w '%{http_code}' localhost:9522/api/actuator/health)" == 200 &&
            "$(curl -s -o /dev/null -w '%{http_code}' localhost:9529/actuator/health)" == 200 ]]; then
         echo "Ready: http://localhost:9522/default/wind-desk/copilot"
         return 0
      fi
      perl -e 'select(undef,undef,undef,5)'
   done
   echo "Orbital or Luna didn't come up; see $STATE/orbital.log and $STATE/copilot.log" >&2
   return 1
}

orbital_down() {
   "$VYNE/tools/dev-stack/orbital-dev" down --name "$STACK" || true
}

# Back to before the install. Orbital and Nebula keep running: Orbital watches taxi.conf and drops
# the package itself. Luna is restarted, because it keeps its copy of the workspace (with the
# package added) in memory, filed under the workspace's pre-install sources.
reset_install() {
   cp "$DEMO/scripts/pristine/taxi.conf" "$DEMO/workspace/energy-desk/taxi.conf"
   restart_luna
}

# Restarts Luna with the command line orbital-dev started it with.
restart_luna() {
   local pid cmd
   pid="$(cat "$STATE/copilot.pid" 2>/dev/null || true)"
   if [[ -z "$pid" ]] || ! kill -0 "$pid" 2>/dev/null; then
      echo "Luna isn't running; start the demo with scripts/start.sh" >&2
      return 1
   fi
   cmd="$(ps -ww -o command= -p "$pid")"
   kill "$pid"
   while kill -0 "$pid" 2>/dev/null; do perl -e 'select(undef,undef,undef,0.5)'; done
   rm -rf "$STATE/orbital_data/copilot/agents/ask-workspaces"
   # shellcheck disable=SC2086 # the command line is split on spaces on purpose
   (cd "$STATE" && { nohup $cmd > "$STATE/copilot.log" 2>&1 < /dev/null & echo $! > "$STATE/copilot.pid"; })
   echo "Waiting for Luna..."
   for _ in $(seq 1 60); do
      if [[ "$(curl -s -o /dev/null -w '%{http_code}' localhost:9529/actuator/health)" == 200 ]]; then
         echo "Ready: http://localhost:9522/default/wind-desk/copilot"
         return 0
      fi
      perl -e 'select(undef,undef,undef,2)'
   done
   echo "Luna didn't come up; see $STATE/copilot.log" >&2
   return 1
}
