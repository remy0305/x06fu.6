"""Summarize frame evidence; accepts one or more pulled JSONL files."""
import collections
import json
import sys

for filename in sys.argv[1:]:
    sessions = collections.defaultdict(list)
    malformed = 0
    with open(filename, encoding="utf-8-sig") as source:
        for line in source:
            try:
                row = json.loads(line)
                sessions[(row["session"], row["analysis_token"], row["camera_binding"])].append(row)
            except (ValueError, KeyError):
                malformed += 1
    print(filename, "malformed rows:", malformed)
    for key, rows in sessions.items():
        print("SESSION", key, "frames", len(rows), "shots", rows[-1]["shots"], "made", rows[-1]["made"])
        reasons = collections.Counter(row["arc_reason"] for row in rows)
        for reason, count in reasons.most_common():
            print(f"  {count:5d} ({count / len(rows):.1%}) {reason}")
        print("  missing log frames:", sum(row.get("log_dropped_frames", 0) for row in rows))
        previous = None
        for row in rows:
            signature = (row["arc_reason"], row["hoop_state"], row["hoop_result"], row["shots"], row["made"])
            if signature != previous:
                print(f"  t={row['source_seconds']:.3f} points={len(row['trajectory'])} "
                      f"state={row['hoop_state']} result={row['hoop_result']} shots={row['shots']} "
                      f"made={row['made']} reason={row['arc_reason']} / {row['hoop_reason']}")
                previous = signature
