#!/bin/bash
# =============================================
# Play the Last Light demo
# =============================================
# Usage: ./run_demo.sh
#   Builds the engine if needed, then plays scenes/DEMO_scene.json.
#   Controls: WASD / arrow keys move, Shift sprints, Space or left click shoots,
#   Esc pauses, R restarts.
# =============================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

CLASSES_DIR="build/classes"
source lib/classpath.sh
CLASSPATH="build/classes${CLASSPATH_SEP}lib/gson-2.14.0.jar"

if [ ! -f "$CLASSES_DIR/userScripts/PlayerController.class" ]; then
    echo "[INFO] Compiling the engine and the demo..."
    ./build.sh
fi

echo "[INFO] Starting Last Light..."
java -cp "$CLASSPATH" main.StandalonePlayer --scene scenes/DEMO_scene.json --assets ./assets
