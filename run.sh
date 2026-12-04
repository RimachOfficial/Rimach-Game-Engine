#!/bin/bash
# =============================================
# Run Rimach Engine Editor
# =============================================
# Usage: ./run.sh
#   If the build directory is missing, rebuilds automatically.
# =============================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

CLASSES_DIR="build/classes"
# Java separates classpath entries with ';' on Windows and ':' elsewhere
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=";" ;;
    *)                    SEP=":" ;;
esac
CLASSPATH="build/classes${SEP}lib/gson-2.14.0.jar"

# --- Rebuild if classes are missing ---
if [ ! -d "$CLASSES_DIR" ] || [ -z "$(ls -A "$CLASSES_DIR" 2>/dev/null)" ]; then
    echo "[INFO] Build directory empty — compiling..."
    ./build.sh --skip-tests
fi

# --- Launch the editor ---
echo "[INFO] Launching Rimach Engine editor..."
java -cp "$CLASSPATH" main.Main
