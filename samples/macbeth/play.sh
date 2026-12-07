#!/bin/bash
# Plays the Macbeth adventure sample in its own window.
# Run from anywhere: ./samples/macbeth/play.sh
set -euo pipefail
cd "$(dirname "${BASH_SOURCE[0]}")/../.."
source lib/classpath.sh
./build.sh
java -cp "build/classes${CLASSPATH_SEP}lib/gson-2.14.0.jar" main.StandalonePlayer \
    --scene samples/macbeth/scenes/room1_scene.json
