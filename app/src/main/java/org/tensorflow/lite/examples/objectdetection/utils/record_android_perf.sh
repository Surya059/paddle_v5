#!/bin/bash

# Package name
PACKAGE="org.tensorflow.lite.examples.objectdetection"

# Output file location
OUTPUT="/Users/rooter/Downloads/app_perf.txt"

# Get the PID of the app
pid=$(adb shell ps | grep "$PACKAGE" | awk '{print $2}')

# Check if PID was found
if [ -z "$pid" ]; then
  echo "App not running or PID not found."
  exit 1
fi

# Collect performance data every second for 30 seconds
adb shell top -o PID,%CPU,RES -p "$pid" -d 1 -n 30 | awk '
  /PID/ {next}
  NF && $1 ~ /^[0-9]+$/ {
    cmd = "date +%Y-%m-%d_%H:%M:%S"
    cmd | getline t
    close(cmd)
    print t, $1, $2, $3
  }
' > "$OUTPUT"

echo "Performance data saved to $OUTPUT"
