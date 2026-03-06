#!/usr/bin/env bash
set -Eeuo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SMOKE_DIR="$ROOT_DIR/.smoke"
CACHE_DIR="$SMOKE_DIR/cache"
RUNTIME_DIR="$SMOKE_DIR/runtime"
REPORT_DIR="$SMOKE_DIR/reports"

require_cmd() {
  command -v "$1" >/dev/null 2>&1 || {
    echo "[setup_runtime] missing command: $1" >&2
    exit 1
  }
}

require_cmd bash
require_cmd java
require_cmd curl
require_cmd python3

mkdir -p "$CACHE_DIR" "$RUNTIME_DIR" "$REPORT_DIR"

echo "[setup_runtime] prepared:"
echo "  smoke_dir=$SMOKE_DIR"
echo "  cache_dir=$CACHE_DIR"
echo "  runtime_dir=$RUNTIME_DIR"
echo "  report_dir=$REPORT_DIR"
