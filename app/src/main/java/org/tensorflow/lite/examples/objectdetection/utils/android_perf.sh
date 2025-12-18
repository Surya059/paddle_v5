#!/bin/bash

PACKAGE="org.tensorflow.lite.examples.objectdetection"
OUTPUT="/Users/rooter/Downloads/app_perf.txt"

pid=$(adb shell ps | grep "$PACKAGE" | awk '{print $2}')

if [ -z "$pid" ]; then
  echo "App not running or PID not found."
  exit 1
fi

echo "Recording... Press Ctrl+C to stop."
echo "Timestamp PID %CPU RES" > "$OUTPUT"

# Infinite loop
while true; do
  line=$(adb shell top -o PID,%CPU,RES -p "$pid" -n 1 -d 1 | grep -E "^[[:space:]]*$pid[[:space:]]")
  if [ -n "$line" ]; then
    timestamp=$(date "+%Y-%m-%d_%H:%M:%S")
    echo "$timestamp $line" | tee -a "$OUTPUT"
  fi
  sleep 1
done
