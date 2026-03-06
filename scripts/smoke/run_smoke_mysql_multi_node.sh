#!/usr/bin/env bash
set -Eeuo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SMOKE_DIR="$ROOT_DIR/.smoke"
CACHE_DIR="$SMOKE_DIR/cache"
RUNTIME_BASE="$SMOKE_DIR/runtime"
REPORT_BASE="$SMOKE_DIR/reports"
PAPER_VERSION="${PAPER_VERSION:-1.21.11}"
MYSQL_IMAGE="${MYSQL_IMAGE:-mysql:8.4.3}"
MYSQL_DB="levelexp"
MYSQL_ROOT_PASSWORD="password"

require_cmd() {
  command -v "$1" >/dev/null 2>&1 || {
    echo "[smoke-mysql-multi] missing command: $1" >&2
    exit 1
  }
}

require_cmd bash
require_cmd java
require_cmd curl
require_cmd python3
require_cmd docker

"$ROOT_DIR/scripts/smoke/setup_runtime.sh"

RUN_ID="$(date '+%Y%m%d_%H%M%S')"
SCENARIO="mysql_multi_node"
RUNTIME_DIR="$RUNTIME_BASE/${RUN_ID}_${SCENARIO}"
REPORT_DIR="$REPORT_BASE/${RUN_ID}/${SCENARIO}"
ASSERTIONS="$REPORT_DIR/assertions.csv"
NODE_A_LOG="$REPORT_DIR/node-a.log"
NODE_B_LOG="$REPORT_DIR/node-b.log"
PAPER_JAR="$CACHE_DIR/paper-${PAPER_VERSION}.jar"
MYSQL_PORT="$(python3 - <<'PY'
import socket
s = socket.socket()
s.bind(("127.0.0.1", 0))
print(s.getsockname()[1])
s.close()
PY
)"
MYSQL_CONTAINER="levelexp-smoke-mysql-multi-${RUN_ID}"
NODE_A_DIR="$RUNTIME_DIR/node-a"
NODE_B_DIR="$RUNTIME_DIR/node-b"
NODE_A_PIPE="$NODE_A_DIR/console.pipe"
NODE_B_PIPE="$NODE_B_DIR/console.pipe"

mkdir -p "$NODE_A_DIR/plugins/LevelEXP" "$NODE_B_DIR/plugins/LevelEXP" "$REPORT_DIR"

find_plugin_jar() {
  local jar
  jar="$(ls -1 "$ROOT_DIR"/build/libs/LevelEXP-*.jar 2>/dev/null | grep -v -- '-plain\.jar$' | /usr/bin/head -n 1 || true)"
  if [[ -z "$jar" || ! -f "$jar" ]]; then
    (cd "$ROOT_DIR" && ./gradlew -q shadowJar >/dev/null)
    jar="$(ls -1 "$ROOT_DIR"/build/libs/LevelEXP-*.jar 2>/dev/null | grep -v -- '-plain\.jar$' | /usr/bin/head -n 1 || true)"
  fi
  [[ -n "$jar" && -f "$jar" ]] || {
    echo "[smoke-mysql-multi] plugin jar not found in build/libs" >&2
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

wait_mysql_ready() {
  local deadline=$((SECONDS + 120))
  while (( SECONDS < deadline )); do
    if docker exec "$MYSQL_CONTAINER" mysqladmin ping -h 127.0.0.1 -uroot -p"$MYSQL_ROOT_PASSWORD" --silent >/dev/null 2>&1; then
      return 0
    fi
    sleep 2
  done
  docker logs --tail 120 "$MYSQL_CONTAINER" >&2 || true
  return 1
}

wait_server_ready() {
  local log_file="$1"
  for _ in $(seq 1 180); do
    if grep -Fq "Done (" "$log_file"; then
      return 0
    fi
    sleep 1
  done
  return 1
}

write_server_props() {
  local target="$1"
  local port="$2"
  cat > "$target/server.properties" <<'PROPS'
motd=LevelEXP MultiNode Smoke
online-mode=false
max-players=10
enable-command-block=false
spawn-protection=0
view-distance=4
simulation-distance=4
allow-flight=true
server-port=__SERVER_PORT__
PROPS
  python3 - <<'PY' "$target/server.properties" "$port"
from pathlib import Path
import sys
path = Path(sys.argv[1])
port = sys.argv[2]
text = path.read_text(encoding="utf-8")
path.write_text(text.replace("__SERVER_PORT__", port), encoding="utf-8")
PY
}

patch_config() {
  local file="$1"
  local node_id="$2"
  local port="$3"
  python3 - <<'PY' "$file" "$node_id" "$port"
from pathlib import Path
import sys
path = Path(sys.argv[1])
node_id = sys.argv[2]
port = sys.argv[3]
text = path.read_text(encoding="utf-8")
text = text.replace("mode: mysql # mysql|sqlite", "mode: mysql # mysql|sqlite")
text = text.replace("enabled: true\n    to: sqlite", "enabled: false\n    to: sqlite", 1)
text = text.replace("    port: 3306", f"    port: {port}", 1)
if "cluster:\n" in text:
    text = text.replace("  node_id: auto", f"  node_id: {node_id}", 1)
else:
    text += f"\ncluster:\n  enabled: true\n  node_id: {node_id}\n"
path.write_text(text, encoding="utf-8")
PY
}

assert_contains() {
  local name="$1"
  local file="$2"
  local needle="$3"
  if grep -Fq "$needle" "$file"; then
    echo "$name,1,$needle" >> "$ASSERTIONS"
  else
    echo "$name,0,$needle" >> "$ASSERTIONS"
  fi
}

assert_not_contains() {
  local name="$1"
  local file="$2"
  local needle="$3"
  if grep -Fq "$needle" "$file"; then
    echo "$name,0,unexpected:$needle" >> "$ASSERTIONS"
  else
    echo "$name,1,not-found:$needle" >> "$ASSERTIONS"
  fi
}

PLUGIN_JAR="$(find_plugin_jar)"
download_paper

docker run -d \
  --name "$MYSQL_CONTAINER" \
  -e MYSQL_ROOT_PASSWORD="$MYSQL_ROOT_PASSWORD" \
  -e MYSQL_DATABASE="$MYSQL_DB" \
  -p "$MYSQL_PORT:3306" \
  "$MYSQL_IMAGE" >/dev/null

if ! wait_mysql_ready; then
  echo "[smoke-mysql-multi] mysql container did not become ready" >&2
  docker rm -f "$MYSQL_CONTAINER" >/dev/null 2>&1 || true
  exit 1
fi

for node_dir in "$NODE_A_DIR" "$NODE_B_DIR"; do
  cp "$PAPER_JAR" "$node_dir/paper.jar"
  cp "$PLUGIN_JAR" "$node_dir/plugins/levelexp.jar"
  cp "$ROOT_DIR/src/main/resources/config.yml" "$node_dir/plugins/LevelEXP/config.yml"
  cp "$ROOT_DIR/src/main/resources/messages.yml" "$node_dir/plugins/LevelEXP/messages.yml"
  cp "$ROOT_DIR/src/main/resources/levels.yml" "$node_dir/plugins/LevelEXP/levels.yml"
  cp "$ROOT_DIR/src/main/resources/rewards.yml" "$node_dir/plugins/LevelEXP/rewards.yml"
  cp "$ROOT_DIR/src/main/resources/progression.yml" "$node_dir/plugins/LevelEXP/progression.yml"
  cp "$ROOT_DIR/src/main/resources/advancements.yml" "$node_dir/plugins/LevelEXP/advancements.yml"
  cat > "$node_dir/eula.txt" <<'EULA'
eula=true
EULA
done

write_server_props "$NODE_A_DIR" "25565"
write_server_props "$NODE_B_DIR" "25566"

patch_config "$NODE_A_DIR/plugins/LevelEXP/config.yml" "node-a" "$MYSQL_PORT"
patch_config "$NODE_B_DIR/plugins/LevelEXP/config.yml" "node-b" "$MYSQL_PORT"

mkfifo "$NODE_A_PIPE"
mkfifo "$NODE_B_PIPE"

cleanup() {
  set +e
  if [[ -n "${NODE_A_PID:-}" ]] && kill -0 "$NODE_A_PID" >/dev/null 2>&1; then
    printf 'stop\n' >&3 2>/dev/null || true
    sleep 1
    kill "$NODE_A_PID" >/dev/null 2>&1 || true
  fi
  if [[ -n "${NODE_B_PID:-}" ]] && kill -0 "$NODE_B_PID" >/dev/null 2>&1; then
    printf 'stop\n' >&4 2>/dev/null || true
    sleep 1
    kill "$NODE_B_PID" >/dev/null 2>&1 || true
  fi
  exec 3>&- 2>/dev/null || true
  exec 4>&- 2>/dev/null || true
  rm -f "$NODE_A_PIPE" "$NODE_B_PIPE"
  docker rm -f "$MYSQL_CONTAINER" >/dev/null 2>&1 || true
}
trap cleanup EXIT

(
  cd "$NODE_A_DIR"
  java -Xms1G -Xmx1G -jar paper.jar --nogui < "$NODE_A_PIPE" > "$NODE_A_LOG" 2>&1
) &
NODE_A_PID=$!

(
  cd "$NODE_B_DIR"
  java -Xms1G -Xmx1G -jar paper.jar --nogui < "$NODE_B_PIPE" > "$NODE_B_LOG" 2>&1
) &
NODE_B_PID=$!

exec 3> "$NODE_A_PIPE"
exec 4> "$NODE_B_PIPE"

if ! wait_server_ready "$NODE_A_LOG"; then
  echo "[smoke-mysql-multi] node-a startup timeout" >&2
  exit 1
fi
if ! wait_server_ready "$NODE_B_LOG"; then
  echo "[smoke-mysql-multi] node-b startup timeout" >&2
  exit 1
fi

TEST_UUID="$(python3 - <<'PY'
import uuid
print(uuid.uuid4())
PY
)"
NOW_MS="$(python3 - <<'PY'
import time
print(int(time.time() * 1000))
PY
)"

docker exec "$MYSQL_CONTAINER" mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -D "$MYSQL_DB" -e \
  "INSERT INTO levelexp_profiles (player_uuid, points, bossbar_enabled, updated_at_epoch_ms) VALUES ('$TEST_UUID', 77, true, $NOW_MS) ON DUPLICATE KEY UPDATE points=VALUES(points), updated_at_epoch_ms=VALUES(updated_at_epoch_ms);"

docker exec "$MYSQL_CONTAINER" mysql -uroot -p"$MYSQL_ROOT_PASSWORD" -D "$MYSQL_DB" -e \
  "INSERT INTO levelexp_cluster_changes (player_uuid, source_node_id, points, level, bossbar_enabled, reason, changed_at_epoch_ms) VALUES ('$TEST_UUID', 'node-a', 77, 2, true, 'smoke:multi-node', $NOW_MS);"

sleep 7
printf 'stop\n' >&3
printf 'stop\n' >&4
wait "$NODE_A_PID"
wait "$NODE_B_PID"
exec 3>&-
exec 4>&-
rm -f "$NODE_A_PIPE" "$NODE_B_PIPE"
trap - EXIT
docker rm -f "$MYSQL_CONTAINER" >/dev/null 2>&1 || true

echo "name,pass,detail" > "$ASSERTIONS"
assert_contains "node_a_enabled_mysql" "$NODE_A_LOG" "LevelEXP enabled. storage=mysql"
assert_contains "node_b_enabled_mysql" "$NODE_B_LOG" "LevelEXP enabled. storage=mysql"
assert_contains "node_b_cluster_poll" "$NODE_B_LOG" "cluster.poll.batch_size="
assert_not_contains "node_a_no_severe" "$NODE_A_LOG" "SEVERE"
assert_not_contains "node_b_no_severe" "$NODE_B_LOG" "SEVERE"

set +e
python3 "$ROOT_DIR/scripts/smoke/generate_cluster_report.py" \
  --scenario "$SCENARIO" \
  --run-id "$RUN_ID" \
  --report-dir "$REPORT_DIR" \
  --assertions "$ASSERTIONS" \
  --node-a-log "$NODE_A_LOG" \
  --node-b-log "$NODE_B_LOG" \
  --fail-on-assert
RESULT=$?
set -e

echo "$REPORT_DIR" > "$REPORT_BASE/latest_mysql_multi_node.txt"
echo "[smoke-mysql-multi] report_dir=$REPORT_DIR"
exit "$RESULT"
