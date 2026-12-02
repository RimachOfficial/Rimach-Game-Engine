#!/bin/bash
# =============================================
# Play the Ember Cave demo
# =============================================
# Usage: ./run_demo.sh
#   Builds the engine if needed, then plays scenes/DEMO_scene.json.
#   Controls: WASD / arrow keys move, Space dashes, R restarts.
# =============================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

CLASSES_DIR="build/classes"
CLASSPATH="build/classes:lib/gson-2.14.0.jar"

if [ ! -f "$CLASSES_DIR/demo/DemoGame.class" ]; then
    echo "[INFO] Compiling the engine and the demo..."
    ./build.sh
fi

echo "[INFO] Starting Ember Cave..."
java -cp "$CLASSPATH" main.StandalonePlayer --scene scenes/DEMO_scene.json --assets ./assets
