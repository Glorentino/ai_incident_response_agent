#!/usr/bin/env bash
# Runs a LogQL query against Loki and prints the result readably.
# Usage: scripts/logql.sh '<query>' [since]    (since defaults to 1h, e.g. 15m, 6h)
curl -s --get localhost:3100/loki/api/v1/query_range \
  --data-urlencode "query=$1" --data-urlencode "since=${2:-1h}" --data-urlencode "limit=20" |
python3 -c '
import sys, json
body = sys.stdin.read()
try:
    data = json.loads(body)
except json.JSONDecodeError:
    sys.exit(f"Loki error: {body.strip()}")
if data.get("status") != "success":
    sys.exit(f"Loki error: {data}")
result = data["data"]["result"]
if not result:
    print("(no results)")
for series in result:
    if data["data"]["resultType"] == "streams":
        for _, line in series["values"]:
            print(line)
    else:
        print(series["metric"], "->", series["values"][-1][1])
'
