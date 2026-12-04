#!/bin/bash
# =============================================
# Rimach Engine — Export Game Script
# =============================================
# Creates a standalone native executable from
# a scene file, bundling the JRE via jpackage.
#
# Prerequisites:
#   - JDK 17+ with jpackage (bundled with the JDK)
#   - A scene file in scenes/ (e.g. DEMO_scene.json)
#
# Usage:
#   ./export_game.sh [--scene DEMO_scene.json] [--name MyGame]
#
# Output:
#   dist/MyGame/          ← native app directory
#   dist/MyGame-*.{deb,rpm,msi,pkg}  ← optional installer
# =============================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

# =============================================
# CONFIGURATION
# =============================================

SCENE_FILE="${SCENE_FILE:-scenes/DEMO_scene.json}"
GAME_NAME="${GAME_NAME:-RimachGame}"
MAIN_CLASS="main.StandalonePlayer"
# Java separates classpath entries with ';' on Windows and ':' elsewhere
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=";" ;;
    *)                    SEP=":" ;;
esac
CLASSPATH="lib/gson-2.14.0.jar"
PLATFORM="${PLATFORM:-linux}"

BUILD_DIR="build/export"
CLASSES_DIR="$BUILD_DIR/classes"
DIST_DIR="dist"
JRE_MIN_VERSION="17"

SRC_DIRS=(
    "src/engine"
    "src/components"
    "src/main"
    "src/userScripts"
    "src/demo"
)

# Colors
COLOR_GREEN='\033[0;32m'
COLOR_RED='\033[0;31m'
COLOR_YELLOW='\033[1;33m'
COLOR_CYAN='\033[0;36m'
COLOR_RESET='\033[0m'

# =============================================
# PARSE ARGUMENTS
# =============================================

while [[ $# -gt 0 ]]; do
    case "$1" in
        --scene)     SCENE_FILE="$2";  shift 2 ;;
        --name)      GAME_NAME="$2";   shift 2 ;;
        --platform)  PLATFORM="$2";   shift 2 ;;
        --debug)     DEBUG_MODE="true"; shift ;;
        --help|-h)
            echo "Usage: $0 [--scene <path>] [--name <name>] [--platform linux|windows] [--debug]"
            echo ""
            echo "  --scene <path>    Scene JSON file to bundle   (default: scenes/DEMO_scene.json)"
            echo "  --name <name>     Output executable name       (default: RimachGame)"
            echo "  --platform <type> Target platform: linux|windows  (default: linux)"
            echo "  --debug           Build with debug HUD overlay  (default: off)"
            echo "  --help, -h        Show this help message"
            exit 0
            ;;
        *) echo "Unknown argument: $1"; exit 1 ;;
    esac
done

# Recompute JAR_FILE after argument parsing so --name takes effect
JAR_FILE="$BUILD_DIR/$GAME_NAME.jar"

echo ""
echo "============================================"
echo "  Rimach Engine — Export Game"
echo "============================================"
echo "  Scene:    $SCENE_FILE"
echo "  Game:     $GAME_NAME"
echo "  Main:     $MAIN_CLASS"
echo "  Platform: $PLATFORM"
echo ""

# =============================================
# VALIDATE PREREQUISITES
# =============================================

echo -e "${COLOR_YELLOW}[1/6] Validating prerequisites...${COLOR_RESET}"

if ! command -v javac &>/dev/null; then
    echo -e "${COLOR_RED}[FAILED] javac not found — install JDK $JRE_MIN_VERSION+${COLOR_RESET}"
    exit 1
fi

# Check javac version (must be 17+)
JAVAC_VER=$(javac -version 2>&1 | grep -oP '\d+' | head -1)
if [[ "$JAVAC_VER" -lt "$JRE_MIN_VERSION" ]]; then
    echo -e "${COLOR_RED}[FAILED] javac version $JAVAC_VER — need $JRE_MIN_VERSION+${COLOR_RESET}"
    exit 1
fi

if ! command -v jpackage &>/dev/null; then
    echo -e "${COLOR_RED}[FAILED] jpackage not found — is JDK $JRE_MIN_VERSION+ fully installed?${COLOR_RESET}"
    exit 1
fi

if [ ! -f "$SCENE_FILE" ]; then
    echo -e "${COLOR_RED}[FAILED] Scene file not found: $SCENE_FILE${COLOR_RESET}"
    exit 1
fi

echo -e "${COLOR_GREEN}[OK] Prerequisites satisfied${COLOR_RESET}"

# =============================================
# PRE-EXPORT VALIDATION
# =============================================

echo -e "${COLOR_YELLOW}Validating scene before export...${COLOR_RESET}"
VALIDATOR_CLASS="testScripts.ExportValidator"
# Compile the validator on-the-fly (it will reuse the later compilation, but we want early feedback)
# Actually we just run it after compilation — moved to after step 3.
# For now just do a lightweight check that the scene file is valid JSON.
if command -v python3 &>/dev/null; then
    if python3 -c "import json; json.load(open('$SCENE_FILE'))" 2>/dev/null; then
        echo -e "${COLOR_GREEN}[OK] Scene JSON is valid${COLOR_RESET}"
    else
        echo -e "${COLOR_RED}[FAILED] Scene file is not valid JSON: $SCENE_FILE${COLOR_RESET}"
        exit 1
    fi
fi

echo ""
# =============================================
# SET UP BUILD DIRECTORIES
# =============================================

echo -e "${COLOR_YELLOW}[2/6] Setting up build directories...${COLOR_RESET}"
rm -rf "$BUILD_DIR"
mkdir -p "$CLASSES_DIR"
mkdir -p "$BUILD_DIR/assets/textures"
mkdir -p "$BUILD_DIR/assets/tilemaps"
mkdir -p "$BUILD_DIR/assets/tilemap_configs"
mkdir -p "$BUILD_DIR/assets/slicing_configs"
mkdir -p "$BUILD_DIR/assets/audio"
mkdir -p "$BUILD_DIR/assets/prefabs"
mkdir -p "$BUILD_DIR/scenes"
echo -e "${COLOR_GREEN}[OK] Build directories created${COLOR_RESET}"

# =============================================
# COMPILE JAVA SOURCES
# =============================================

echo -e "${COLOR_YELLOW}[3/6] Compiling Java sources...${COLOR_RESET}"
JAVA_FILES=$(find "${SRC_DIRS[@]}" -name "*.java" 2>/dev/null | sort || true)

if [ -z "$JAVA_FILES" ]; then
    echo -e "${COLOR_RED}[FAILED] No Java source files found${COLOR_RESET}"
    exit 1
fi

javac -d "$CLASSES_DIR" -cp "$CLASSPATH" -sourcepath src $JAVA_FILES 2>&1 || {
    echo -e "${COLOR_RED}[FAILED] Compilation failed${COLOR_RESET}"
    exit 1
}
echo -e "${COLOR_GREEN}[OK] Compilation succeeded ($(echo "$JAVA_FILES" | wc -l) files)${COLOR_RESET}"

# =============================================
# COPY ASSETS & SCENES
# =============================================

echo -e "${COLOR_YELLOW}[4/6] Copying assets and scene files...${COLOR_RESET}"

if [ -d "assets/textures" ] && [ "$(ls -A assets/textures 2>/dev/null)" ]; then
    cp -r assets/textures/* "$BUILD_DIR/assets/textures/" 2>/dev/null || true
fi
if [ -d "assets/tilemaps" ] && [ "$(ls -A assets/tilemaps 2>/dev/null)" ]; then
    cp -r assets/tilemaps/* "$BUILD_DIR/assets/tilemaps/" 2>/dev/null || true
fi
if [ -d "assets/tilemap_configs" ] && [ "$(ls -A assets/tilemap_configs 2>/dev/null)" ]; then
    cp -r assets/tilemap_configs/* "$BUILD_DIR/assets/tilemap_configs/" 2>/dev/null || true
fi
if [ -d "assets/slicing_configs" ] && [ "$(ls -A assets/slicing_configs 2>/dev/null)" ]; then
    cp -r assets/slicing_configs/* "$BUILD_DIR/assets/slicing_configs/" 2>/dev/null || true
fi
if [ -d "assets/audio" ] && [ "$(ls -A assets/audio 2>/dev/null)" ]; then
    cp -r assets/audio/* "$BUILD_DIR/assets/audio/" 2>/dev/null || true
fi
if [ -d "assets/prefabs" ] && [ "$(ls -A assets/prefabs 2>/dev/null)" ]; then
    cp -r assets/prefabs/* "$BUILD_DIR/assets/prefabs/" 2>/dev/null || true
fi

# Copy the scene file renaming it to scene.json for the default lookup path
cp "$SCENE_FILE" "$BUILD_DIR/scenes/$(basename "$SCENE_FILE")"

# Rewrite any hardcoded absolute paths in the copied scene JSON to relative paths.
# This ensures the scene works when the exported game is run from any directory
# or on a different machine (e.g. Windows friend's PC).
SCENE_COPY="$BUILD_DIR/scenes/$(basename "$SCENE_FILE")"
if [ -f "$SCENE_COPY" ]; then
    sed -i "s|/home/[^/]*/[^/]*/assets/|assets/|g" "$SCENE_COPY" 2>/dev/null || true
    sed -i "s|/home/[^/]*/[^/]*/Native_Game/||g" "$SCENE_COPY" 2>/dev/null || true
    # Strip any remaining absolute paths that look like Linux home dirs
    sed -i 's|"/home/[a-zA-Z][a-zA-Z]*/|"|g' "$SCENE_COPY" 2>/dev/null || true
fi

# Copy the user's settings.properties so exported game uses the same
# resolution, audio volumes, etc. as configured in Preferences.
if [ -f "settings.properties" ]; then
    cp "settings.properties" "$BUILD_DIR/"
fi

echo -e "${COLOR_GREEN}[OK] Assets and scene files copied${COLOR_RESET}"

# =============================================
# BUILD FAT JAR
# =============================================

echo -e "${COLOR_YELLOW}[5/6] Building fat JAR...${COLOR_RESET}"

# Extract gson classes into the classes directory so we can jar them together
if [ -f "lib/gson-2.14.0.jar" ]; then
    cd "$CLASSES_DIR"
    jar xf "$SCRIPT_DIR/lib/gson-2.14.0.jar" 2>/dev/null || true
    cd "$SCRIPT_DIR"
fi

# Create manifest
mkdir -p "$BUILD_DIR/META-INF"
cat > "$BUILD_DIR/META-INF/MANIFEST.MF" <<MANIFEST
Manifest-Version: 1.0
Main-Class: $MAIN_CLASS
Class-Path: .
MANIFEST

# Build the JAR
cd "$CLASSES_DIR"
jar cfm "$SCRIPT_DIR/$JAR_FILE" "$SCRIPT_DIR/$BUILD_DIR/META-INF/MANIFEST.MF" .
cd "$SCRIPT_DIR"
echo -e "${COLOR_GREEN}[OK] Fat JAR created: $JAR_FILE${COLOR_RESET}"

# =============================================
# PACKAGE FOR TARGET PLATFORM
# =============================================

echo -e "${COLOR_YELLOW}[6/6] Packaging for $PLATFORM...${COLOR_RESET}"

mkdir -p "$DIST_DIR"

# Remove previous export for this game name so jpackage doesn't fail
rm -rf "$DIST_DIR/$GAME_NAME"

# Determine the scene basename for the default --scene arg
SCENE_BASENAME=$(basename "$SCENE_FILE")

case "$PLATFORM" in
    linux)
        # Build jpackage options array (one --java-options per JVM flag)
        JPACKAGE_OPTS=(
            --type app-image
            --name "$GAME_NAME"
            --input "$BUILD_DIR"
            --main-jar "$GAME_NAME.jar"
            --main-class "$MAIN_CLASS"
            --dest "$DIST_DIR"
            --resource-dir "$BUILD_DIR"
            --add-modules java.base,java.desktop,java.logging,jdk.unsupported
            --java-options "--add-opens java.base/java.lang=ALL-UNNAMED"
        )
        if [[ "${DEBUG_MODE:-false}" == "true" ]]; then
            JPACKAGE_OPTS+=(--arguments "--debug")
        fi
        JPACKAGE_OPTS+=(--verbose)

        jpackage "${JPACKAGE_OPTS[@]}" 2>&1 || {
            echo -e "${COLOR_RED}[FAILED] jpackage failed${COLOR_RESET}"
            exit 1
        }

        echo ""
        echo -e "${COLOR_GREEN}============================================${COLOR_RESET}"
        echo -e "${COLOR_GREEN}  Export complete!${COLOR_RESET}"
        echo -e "${COLOR_GREEN}============================================${COLOR_RESET}"
        echo ""
        echo "  Native app at:    $DIST_DIR/$GAME_NAME/"
        if [ -f "$DIST_DIR/$GAME_NAME/$GAME_NAME" ]; then
            echo "  Executable:       $DIST_DIR/$GAME_NAME/$GAME_NAME"
        elif [ -f "$DIST_DIR/$GAME_NAME/bin/$GAME_NAME" ]; then
            echo "  Executable:       $DIST_DIR/$GAME_NAME/bin/$GAME_NAME"
        fi
        echo ""
        echo "  Scene bundled:    $SCENE_FILE"
        echo "  Assets bundled:   assets/"
        echo ""
        echo "  To run manually without jpackage:"
        echo "    java -cp \"$CLASSES_DIR${SEP}lib/gson-2.14.0.jar\" $MAIN_CLASS --scene $SCENE_BASENAME --assets ./assets"
        echo ""
        ;;

    windows)
        OUTDIR="$DIST_DIR/${GAME_NAME}_windows"
        rm -rf "$OUTDIR"
        mkdir -p "$OUTDIR/assets/textures"
        mkdir -p "$OUTDIR/assets/tilemaps"
        mkdir -p "$OUTDIR/assets/tilemap_configs"
        mkdir -p "$OUTDIR/assets/slicing_configs"
        mkdir -p "$OUTDIR/assets/audio"
        mkdir -p "$OUTDIR/assets/prefabs"
        mkdir -p "$OUTDIR/scenes"

        # Copy the fat JAR
        cp "$JAR_FILE" "$OUTDIR/"

        # Copy assets
        if [ -d "assets/textures" ] && [ "$(ls -A assets/textures 2>/dev/null)" ]; then
            cp -r assets/textures/* "$OUTDIR/assets/textures/" 2>/dev/null || true
        fi
        if [ -d "assets/tilemaps" ] && [ "$(ls -A assets/tilemaps 2>/dev/null)" ]; then
            cp -r assets/tilemaps/* "$OUTDIR/assets/tilemaps/" 2>/dev/null || true
        fi
        if [ -d "assets/tilemap_configs" ] && [ "$(ls -A assets/tilemap_configs 2>/dev/null)" ]; then
            cp -r assets/tilemap_configs/* "$OUTDIR/assets/tilemap_configs/" 2>/dev/null || true
        fi
        if [ -d "assets/slicing_configs" ] && [ "$(ls -A assets/slicing_configs 2>/dev/null)" ]; then
            cp -r assets/slicing_configs/* "$OUTDIR/assets/slicing_configs/" 2>/dev/null || true
        fi
        if [ -d "assets/audio" ] && [ "$(ls -A assets/audio 2>/dev/null)" ]; then
            cp -r assets/audio/* "$OUTDIR/assets/audio/" 2>/dev/null || true
        fi
        if [ -d "assets/prefabs" ] && [ "$(ls -A assets/prefabs 2>/dev/null)" ]; then
            cp -r assets/prefabs/* "$OUTDIR/assets/prefabs/" 2>/dev/null || true
        fi

        # Copy user's settings.properties so exported game matches Preferences resolution
        if [ -f "settings.properties" ]; then
            cp "settings.properties" "$OUTDIR/"
        fi

        # Copy scene file
        cp "$SCENE_FILE" "$OUTDIR/scenes/$SCENE_BASENAME"

        # Rewrite any hardcoded absolute paths in the copied scene JSON to relative paths.
        # This ensures the scene works when the exported game is run from any directory
        # or on a different machine (e.g. Windows friend's PC).
        SCENE_COPY_WIN="$OUTDIR/scenes/$SCENE_BASENAME"
        if [ -f "$SCENE_COPY_WIN" ]; then
            sed -i "s|/home/[^/]*/[^/]*/assets/|assets/|g" "$SCENE_COPY_WIN" 2>/dev/null || true
            sed -i "s|/home/[^/]*/[^/]*/Native_Game/||g" "$SCENE_COPY_WIN" 2>/dev/null || true
            # Strip any remaining absolute paths that look like Linux home dirs
            sed -i 's|"/home/[a-zA-Z][a-zA-Z]*/|"|g' "$SCENE_COPY_WIN" 2>/dev/null || true
        fi

        # Determine debug flag for Windows launcher
        WIN_DEBUG_ARG=""
        if [[ "${DEBUG_MODE:-false}" == "true" ]]; then
            WIN_DEBUG_ARG=" --debug"
        fi

        # Create run.bat for Windows
        cat > "$OUTDIR/run.bat" <<BAT
@echo off
REM =============================================
REM ${GAME_NAME} — Windows Launcher
REM =============================================
java -jar ${GAME_NAME}.jar --scene scenes\\${SCENE_BASENAME} --assets assets${WIN_DEBUG_ARG}
if errorlevel 1 (
    echo.
    echo ERROR: Make sure Java 17+ is installed.
    echo Download from: https://adoptium.net/
    pause
)
BAT

        # Create a README
        cat > "$OUTDIR/README.txt" <<README
${GAME_NAME}

How to play:
  1. Make sure Java 17+ is installed (https://adoptium.net/)
  2. Double-click run.bat

Or from command prompt:
  java -jar ${GAME_NAME}.jar --scene scenes/${SCENE_BASENAME} --assets assets${WIN_DEBUG_ARG}

Assets: assets/
Scene:  scenes/${SCENE_BASENAME}
README

        echo ""
        echo -e "${COLOR_GREEN}============================================${COLOR_RESET}"
        echo -e "${COLOR_GREEN}  Export complete!${COLOR_RESET}"
        echo -e "${COLOR_GREEN}============================================${COLOR_RESET}"
        echo ""
        echo "  Windows bundle at:    $OUTDIR/"
        echo "  Launcher:             $OUTDIR/run.bat"
        echo ""
        echo "  Zip the whole folder to distribute:"
        echo "    cd $DIST_DIR && zip -r ${GAME_NAME}_windows.zip ${GAME_NAME}_windows/"
        echo ""
        ;;

    *)
        echo -e "${COLOR_RED}[FAILED] Unknown platform: $PLATFORM (use linux or windows)${COLOR_RESET}"
        exit 1
        ;;
esac
