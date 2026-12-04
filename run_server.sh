#!/bin/bash
# =============================================
# Run Rimach Engine Dedicated Server
# =============================================
# Usage: run_server.sh <scene_path>
# Launches a headless dedicated game server in a new terminal.
# =============================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

SCENE_PATH="${1:-scene.json}"
if [ ! -f "$SCENE_PATH" ] && [ ! -f "$SCRIPT_DIR/$SCENE_PATH" ]; then
    echo "Error: Scene file '$SCENE_PATH' not found."
    echo "Usage: $0 <scene_path>"
    exit 1
fi

# Resolve to absolute path
if [ -f "$SCENE_PATH" ]; then
    SCENE_ABS="$(cd "$(dirname "$SCENE_PATH")" && pwd)/$(basename "$SCENE_PATH")"
else
    SCENE_ABS="$(cd "$SCRIPT_DIR" && pwd)/scenes/$(basename "$SCENE_PATH")"
fi

cd "$SCRIPT_DIR"
# Java separates classpath entries with ';' on Windows and ':' elsewhere
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=";" ;;
    *)                    SEP=":" ;;
esac
CP="build/classes${SEP}lib/gson-2.14.0.jar"
CMD="java -cp \"$CP\" main.StandalonePlayer --server --scene \"$SCENE_ABS\""

# Try to open a new terminal window
if command -v gnome-terminal &>/dev/null; then
    gnome-terminal --title "Rimach Server [$SCENE_ABS]" -- bash -c "$CMD; echo; echo '=== Server stopped. Press Enter to close ==='; read"
elif command -v xterm &>/dev/null; then
    xterm -T "Rimach Server" -e "$CMD; echo; echo '=== Server stopped. Press Enter to close ==='; read"
elif command -v konsole &>/dev/null; then
    konsole --new-tab -p tabtitle="Rimach Server" -e "$CMD; echo; echo '=== Server stopped. Press Enter to close ==='; read"
elif command -v mate-terminal &>/dev/null; then
    mate-terminal --title "Rimach Server" -e "$CMD; echo; echo '=== Server stopped. Press Enter to close ==='; read"
else
    # Fallback: run in current terminal
    echo "No supported terminal found. Running in this terminal..."
    eval "$CMD"
fi