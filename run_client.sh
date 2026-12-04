#!/bin/bash
# =============================================
# Run Rimach Engine Networked Client
# =============================================
# Usage: run_client.sh <scene_path> [server_address]
#   server_address defaults to 127.0.0.1:5455
# Launches a client that connects to a game server in a new terminal.
# =============================================

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

SCENE_PATH="${1:-scene.json}"
SERVER_ADDR="${2:-127.0.0.1:5455}"

if [ ! -f "$SCENE_PATH" ] && [ ! -f "$SCRIPT_DIR/$SCENE_PATH" ]; then
    echo "Error: Scene file '$SCENE_PATH' not found."
    echo "Usage: $0 <scene_path> [server_address]"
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
CMD="java -cp \"$CP\" main.StandalonePlayer --connect \"$SERVER_ADDR\" --scene \"$SCENE_ABS\""

# Try to open a new terminal window
if command -v gnome-terminal &>/dev/null; then
    gnome-terminal --title "Rimach Client [$SERVER_ADDR]" -- bash -c "$CMD; echo; echo '=== Client closed. Press Enter to exit ==='; read"
elif command -v xterm &>/dev/null; then
    xterm -T "Rimach Client" -e "$CMD; echo; echo '=== Client closed. Press Enter to exit ==='; read"
elif command -v konsole &>/dev/null; then
    konsole --new-tab -p tabtitle="Rimach Client" -e "$CMD; echo; echo '=== Client closed. Press Enter to exit ==='; read"
elif command -v mate-terminal &>/dev/null; then
    mate-terminal --title "Rimach Client" -e "$CMD; echo; echo '=== Client closed. Press Enter to exit ==='; read"
else
    echo "No supported terminal found. Running in this terminal..."
    eval "$CMD"
fi