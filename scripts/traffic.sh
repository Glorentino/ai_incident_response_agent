#!/usr/bin/env bash
# Sends steady fake customer traffic to the shop: two requests every half second.
# Usage: scripts/traffic.sh [seconds]   (default 120)
end=$((SECONDS + ${1:-120}))
skus=(KEYBOARD-01 MOUSE-01 MONITOR-01)
while [ $SECONDS -lt $end ]; do
  sku=${skus[$((RANDOM % 3))]}
  curl -s -o /dev/null "localhost:8081/api/inventory/$sku" &
  curl -s -o /dev/null -X POST localhost:8081/api/orders \
    -H 'Content-Type: application/json' -d "{\"sku\":\"$sku\",\"quantity\":1}" &
  sleep 0.5
done
wait
