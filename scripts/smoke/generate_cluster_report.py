#!/usr/bin/env python3
import argparse
import csv
import json
from datetime import datetime, timezone
from pathlib import Path


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Generate cluster smoke report artifacts")
    parser.add_argument("--scenario", required=True)
    parser.add_argument("--run-id", required=True)
    parser.add_argument("--report-dir", required=True)
    parser.add_argument("--assertions", required=True)
    parser.add_argument("--node-a-log", required=True)
    parser.add_argument("--node-b-log", required=True)
    parser.add_argument("--fail-on-assert", action="store_true")
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    report_dir = Path(args.report_dir)
    assertions_path = Path(args.assertions)
    node_a_log = Path(args.node_a_log)
    node_b_log = Path(args.node_b_log)

    rows = []
    with assertions_path.open("r", encoding="utf-8") as handle:
        reader = csv.DictReader(handle)
        for row in reader:
            passed = str(row.get("pass", "0")).strip() == "1"
            rows.append(
                {
                    "name": row.get("name", "").strip(),
                    "passed": passed,
                    "detail": row.get("detail", "").strip(),
                }
            )

    total = len(rows)
    passed = len([r for r in rows if r["passed"]])
    failed = total - passed
    status = "PASS" if failed == 0 else "FAIL"

    report_json = {
        "run_id": args.run_id,
        "scenario": args.scenario,
        "status": status,
        "timestamp_utc": datetime.now(timezone.utc).isoformat(),
        "total_assertions": total,
        "passed_assertions": passed,
        "failed_assertions": failed,
        "node_a_log": str(node_a_log),
        "node_b_log": str(node_b_log),
        "assertions": rows,
    }
    (report_dir / "report.json").write_text(json.dumps(report_json, indent=2), encoding="utf-8")

    lines = [
        f"# Cluster Smoke Report - {args.scenario}",
        "",
        f"- run_id: `{args.run_id}`",
        f"- status: **{status}**",
        f"- assertions: `{passed}/{total}` passed",
        f"- node_a_log: `{node_a_log}`",
        f"- node_b_log: `{node_b_log}`",
        "",
        "| assertion | pass | detail |",
        "|---|---|---|",
    ]
    for row in rows:
        lines.append(f"| {row['name']} | {'YES' if row['passed'] else 'NO'} | {row['detail']} |")

    (report_dir / "report.md").write_text("\n".join(lines) + "\n", encoding="utf-8")

    if args.fail_on_assert and failed > 0:
        return 1
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
