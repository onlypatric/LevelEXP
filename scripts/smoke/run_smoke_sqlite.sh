#!/usr/bin/env bash
set -Eeuo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SMOKE_DIR="$ROOT_DIR/.smoke"
CACHE_DIR="$SMOKE_DIR/cache"
RUNTIME_BASE="$SMOKE_DIR/runtime"
REPORT_BASE="$SMOKE_DIR/reports"
PAPER_VERSION="${PAPER_VERSION:-1.21.11}"

require_cmd() {
  command -v "$1" >/dev/null 2>&1 || {
    echo "[smoke-sqlite] missing command: $1" >&2
    exit 1
  }
}

require_cmd bash
require_cmd java
require_cmd curl
require_cmd python3

"$ROOT_DIR/scripts/smoke/setup_runtime.sh"

RUN_ID="$(date '+%Y%m%d_%H%M%S')"
SCENARIO="sqlite"
RUNTIME_DIR="$RUNTIME_BASE/${RUN_ID}_${SCENARIO}"
REPORT_DIR="$REPORT_BASE/${RUN_ID}/${SCENARIO}"
SERVER_LOG="$REPORT_DIR/server.log"
ASSERTIONS="$REPORT_DIR/assertions.csv"
PIPE_PATH="$RUNTIME_DIR/console.pipe"
PAPER_JAR="$CACHE_DIR/paper-${PAPER_VERSION}.jar"

mkdir -p "$RUNTIME_DIR/plugins" "$RUNTIME_DIR/config" "$REPORT_DIR"

find_plugin_jar() {
  local jar
  jar="$(ls -1 "$ROOT_DIR"/build/libs/LevelEXP-*.jar 2>/dev/null | grep -v -- '-plain\.jar$' | /usr/bin/head -n 1 || true)"
  if [[ -z "$jar" || ! -f "$jar" ]]; then
    (cd "$ROOT_DIR" && ./gradlew -q shadowJar >/dev/null)
    jar="$(ls -1 "$ROOT_DIR"/build/libs/LevelEXP-*.jar 2>/dev/null | grep -v -- '-plain\.jar$' | /usr/bin/head -n 1 || true)"
  fi
  [[ -n "$jar" && -f "$jar" ]] || {
    echo "[smoke-sqlite] plugin jar not found in build/libs" >&2
    exit 1
  }
  echo "$jar"
}

download_paper() {
  if [[ -f "$PAPER_JAR" ]]; then
    return
  fi

  local builds_json build_number paper_file paper_url
  builds_json="$(curl -fsSL "https://api.papermc.io/v2/projects/paper/versions/${PAPER_VERSION}/builds")"
  build_number="$(python3 - <<'PY' "$builds_json"
import json
import sys
payload = json.loads(sys.argv[1])
print(max(item["build"] for item in payload.get("builds", [])))
PY
)"
  paper_file="paper-${PAPER_VERSION}-${build_number}.jar"
  paper_url="https://api.papermc.io/v2/projects/paper/versions/${PAPER_VERSION}/builds/${build_number}/downloads/${paper_file}"
  curl -fL "$paper_url" -o "$PAPER_JAR"
}

assert_contains() {
  local name="$1"
  local needle="$2"
  if grep -Fq "$needle" "$SERVER_LOG"; then
    echo "$name,1,$needle" >> "$ASSERTIONS"
  else
    echo "$name,0,$needle" >> "$ASSERTIONS"
  fi
}

assert_not_contains() {
  local name="$1"
  local needle="$2"
  if grep -Fq "$needle" "$SERVER_LOG"; then
    echo "$name,0,unexpected:$needle" >> "$ASSERTIONS"
  else
    echo "$name,1,not-found:$needle" >> "$ASSERTIONS"
  fi
}

send_cmd() {
  local cmd="$1"
  printf '%s\n' "$cmd" >&3
  sleep 1
}

PLUGIN_JAR="$(find_plugin_jar)"
download_paper

cp "$PAPER_JAR" "$RUNTIME_DIR/paper.jar"
cp "$PLUGIN_JAR" "$RUNTIME_DIR/plugins/levelexp.jar"

mkdir -p "$RUNTIME_DIR/plugins/LevelEXP"
cp "$ROOT_DIR/src/main/resources/config.yml" "$RUNTIME_DIR/plugins/LevelEXP/config.yml"
cp "$ROOT_DIR/src/main/resources/messages.yml" "$RUNTIME_DIR/plugins/LevelEXP/messages.yml"
cp "$ROOT_DIR/src/main/resources/levels.yml" "$RUNTIME_DIR/plugins/LevelEXP/levels.yml"
cp "$ROOT_DIR/src/main/resources/rewards.yml" "$RUNTIME_DIR/plugins/LevelEXP/rewards.yml"

python3 - <<'PY' "$RUNTIME_DIR/plugins/LevelEXP/config.yml"
from pathlib import Path
import sys
p = Path(sys.argv[1])
text = p.read_text(encoding="utf-8")
text = text.replace("mode: mysql # mysql|sqlite", "mode: sqlite # mysql|sqlite")
text = text.replace("enabled: true\n    to: sqlite", "enabled: false\n    to: sqlite", 1)
p.write_text(text, encoding="utf-8")
PY

cat > "$RUNTIME_DIR/eula.txt" <<'EULA'
eula=true
EULA

cat > "$RUNTIME_DIR/server.properties" <<'PROPS'
motd=LevelEXP Smoke SQLite
online-mode=false
max-players=10
enable-command-block=false
spawn-protection=0
view-distance=4
simulation-distance=4
allow-flight=true
PROPS

mkfifo "$PIPE_PATH"

cleanup() {
  set +e
  if [[ -n "${SERVER_PID:-}" ]] && kill -0 "$SERVER_PID" >/dev/null 2>&1; then
    printf 'stop\n' >&3 2>/dev/null || true
    sleep 2
    kill "$SERVER_PID" >/dev/null 2>&1 || true
  fi
  exec 3>&- 2>/dev/null || true
  rm -f "$PIPE_PATH"
}
trap cleanup EXIT

(
  cd "$RUNTIME_DIR"
  java -Xms1G -Xmx1G -jar paper.jar --nogui < "$PIPE_PATH" > "$SERVER_LOG" 2>&1
) &
SERVER_PID=$!
exec 3> "$PIPE_PATH"

ready=0
for _ in $(seq 1 180); do
  if grep -Fq "Done (" "$SERVER_LOG"; then
    ready=1
    break
  fi
  sleep 1
done

if [[ "$ready" -ne 1 ]]; then
  echo "[smoke-sqlite] server startup timeout" >&2
  exit 1
fi

send_cmd "levelexp get"
send_cmd "levelexp add missing 5"
send_cmd "levelexp remove missing 3"
send_cmd "levelexp set missing 100"
send_cmd "levelexp recompute missing"
send_cmd "levelexp bossbar on"
send_cmd "levelexp bossbar off"
send_cmd "stop"

wait "$SERVER_PID"
exec 3>&-
rm -f "$PIPE_PATH"
trap - EXIT

echo "name,pass,detail" > "$ASSERTIONS"
assert_contains "plugin_enabled_sqlite" "LevelEXP enabled. storage=sqlite"
assert_contains "command_player_only" "Comando solo per player"
assert_contains "command_player_not_found" "Player non trovato"
assert_not_contains "no_severe" "SEVERE"

set +e
python3 "$ROOT_DIR/scripts/smoke/generate_report.py" \
  --scenario "$SCENARIO" \
  --run-id "$RUN_ID" \
  --report-dir "$REPORT_DIR" \
  --assertions "$ASSERTIONS" \
  --server-log "$SERVER_LOG" \
  --fail-on-assert
RESULT=$?
set -e

echo "$REPORT_DIR" > "$REPORT_BASE/latest_sqlite.txt"
echo "[smoke-sqlite] report_dir=$REPORT_DIR"
exit "$RESULT"
