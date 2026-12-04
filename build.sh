#!/bin/bash
# =============================================
# Rimach Engine — Build Script
# =============================================
# Usage:
#   ./build.sh              # Build only (default, no tests)
#   ./build.sh --run-tests  # Build + run tests
#   ./build.sh --skip-tests # Build only (explicit, same as default)
#   ./build.sh --test-only  # Only run tests (skip build)
#   ./build.sh --clean      # Clean build directory first
#   ./build.sh --validate   # Only validate JSON scene files
#   ./build.sh --user-scripts  # Rebuild the editor's compiled scripts in bin/
#                              # (run after git pull; builds the engine first if needed)
# =============================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

BUILD_DIR="build"
CLASSES_DIR="$BUILD_DIR/classes"
ASSETS_DIR="$BUILD_DIR/assets"
SCENES_DIR="$BUILD_DIR/scenes"
DOCS_DIR="docs/api"

# Java separates classpath entries with ';' on Windows and ':' elsewhere
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*) SEP=";" ;;
    *)                    SEP=":" ;;
esac
CLASSPATH="lib/gson-2.14.0.jar"
SRC_DIRS=(
    "src/engine"
    "src/components"
    "src/main"
    "src/userScripts"
    "src/demo"
    "src/testScripts"
    "src/engine/net"
)

COLOR_GREEN='\033[0;32m'
COLOR_RED='\033[0;31m'
COLOR_YELLOW='\033[1;33m'
COLOR_CYAN='\033[0;36m'
COLOR_RESET='\033[0m'

PASS=0
FAIL=0

step_done() {
    echo -e "${COLOR_GREEN}[OK] $1${COLOR_RESET}"
    PASS=$((PASS + 1))
}

step_fail() {
    echo -e "${COLOR_RED}[FAILED] $1${COLOR_RESET}"
    FAIL=$((FAIL + 1))
}

step_info() {
    echo -e "${COLOR_CYAN}[INFO] $1${COLOR_RESET}"
}

# =============================================
# PARSE ARGUMENTS
# =============================================

SKIP_TESTS=true
TEST_ONLY=false
DO_CLEAN=false
VALIDATE_ONLY=false
USER_SCRIPTS=false

for arg in "$@"; do
    case "$arg" in
        --skip-tests) SKIP_TESTS=true ;;
        --run-tests)  SKIP_TESTS=false ;;
        --test-only)  TEST_ONLY=true; SKIP_TESTS=false ;;
        --clean)      DO_CLEAN=true ;;
        --validate)   VALIDATE_ONLY=true ;;
        --user-scripts|--user_scripts) USER_SCRIPTS=true ;;
        *)            echo "Unknown argument: $arg"; exit 1 ;;
    esac
done

# =============================================
# HEADER
# =============================================

echo ""
echo "============================================"
echo "  Rimach Engine — Build Script"
echo "============================================"
echo ""

if $VALIDATE_ONLY; then
    echo "  Mode: Validate only"
fi
if $TEST_ONLY; then
    echo "  Mode: Test only"
fi
if $DO_CLEAN; then
    echo "  Mode: Clean build"
fi
if $USER_SCRIPTS; then
    echo "  Mode: Rebuild user scripts in bin/"
fi
echo ""

# --user-scripts on its own only rebuilds the scripts, unless the engine
# hasn't been built yet (the scripts are compiled against it).
SKIP_MAIN_BUILD=false
if $USER_SCRIPTS && ! $DO_CLEAN && [ -d "$CLASSES_DIR/engine" ]; then
    SKIP_MAIN_BUILD=true
fi

# =============================================
# VALIDATE JSON SCENE FILES
# =============================================

validate_scenes() {
    echo -e "${COLOR_YELLOW}[1/5] Validating scene JSON files...${COLOR_RESET}"

    if ! command -v python3 &>/dev/null && ! command -v jq &>/dev/null; then
        step_info "Neither python3 nor jq found — skipping JSON validation"
        return
    fi

    scene_files=(scenes/*_scene.json)
    if [ ! -e "${scene_files[0]}" ]; then
        step_info "No scene files found in scenes/"
        return
    fi

    all_valid=true
    for file in "${scene_files[@]}"; do
        if command -v python3 &>/dev/null; then
            if python3 -m json.tool "$file" >/dev/null 2>&1; then
                echo "    Valid: $(basename "$file")"
            else
                echo -e "    ${COLOR_RED}INVALID: $(basename "$file")${COLOR_RESET}"
                python3 -m json.tool "$file" 2>&1 | head -5
                all_valid=false
            fi
        elif command -v jq &>/dev/null; then
            if jq . "$file" >/dev/null 2>&1; then
                echo "    Valid: $(basename "$file")"
            else
                echo -e "    ${COLOR_RED}INVALID: $(basename "$file")${COLOR_RESET}"
                jq . "$file" 2>&1 | head -5
                all_valid=false
            fi
        fi
    done

    if $all_valid; then
        step_done "All scene files are valid JSON"
    else
        step_fail "One or more scene files are invalid"
    fi
}

# =============================================
# CLEAN
# =============================================

if $DO_CLEAN; then
    echo -e "${COLOR_YELLOW}[Clean] Removing build directory...${COLOR_RESET}"
    rm -rf "$BUILD_DIR"
    step_done "Build directory cleaned"
fi

# =============================================
# BUILD
# =============================================

if ! $TEST_ONLY && ! $VALIDATE_ONLY && ! $SKIP_MAIN_BUILD; then
    echo -e "${COLOR_YELLOW}[2/5] Setting up build directories...${COLOR_RESET}"
    mkdir -p "$CLASSES_DIR"
    mkdir -p "$ASSETS_DIR/textures"
    mkdir -p "$ASSETS_DIR/tilemaps"
    mkdir -p "$ASSETS_DIR/tilemap_configs"
    mkdir -p "$SCENES_DIR"
    step_done "Build directories created"

    # --- Find all Java source files ---
    echo -e "${COLOR_YELLOW}[3/5] Compiling Java sources...${COLOR_RESET}"
    JAVA_FILES=$(find "${SRC_DIRS[@]}" -name "*.java" 2>/dev/null | sort || true)

    if [ -z "$JAVA_FILES" ]; then
        step_fail "No Java source files found in: ${SRC_DIRS[*]}"
        exit 1
    fi

    # Check if we have a valid JDK (javac available)
    if ! command -v javac &>/dev/null; then
        step_fail "javac not found — is JDK 17+ installed and on your PATH?"
        exit 1
    fi

    # Compile
    # We include the current directory in classpath for package resolution
    javac -d "$CLASSES_DIR" -cp "$CLASSPATH" -sourcepath src $JAVA_FILES 2>&1 || {
        step_fail "Compilation failed"
        exit 1
    }
    step_done "Compilation succeeded ($(echo "$JAVA_FILES" | wc -l) files)"

    # --- Copy assets ---
    echo -e "${COLOR_YELLOW}[4/5] Copying assets...${COLOR_RESET}"
    
    if [ -d "assets/textures" ] && [ "$(ls -A assets/textures 2>/dev/null)" ]; then
        cp -r assets/textures/* "$ASSETS_DIR/textures/" 2>/dev/null || true
        step_info "Textures copied"
    else
        step_info "No textures to copy"
    fi

    if [ -d "assets/tilemaps" ] && [ "$(ls -A assets/tilemaps 2>/dev/null)" ]; then
        cp -r assets/tilemaps/* "$ASSETS_DIR/tilemaps/" 2>/dev/null || true
        step_info "Tilemaps copied"
    else
        step_info "No tilemaps to copy"
    fi

    if [ -d "assets/tilemap_configs" ] && [ "$(ls -A assets/tilemap_configs 2>/dev/null)" ]; then
        cp -r assets/tilemap_configs/* "$ASSETS_DIR/tilemap_configs/" 2>/dev/null || true
        step_info "Tilemap configs copied"
    else
        step_info "No tilemap configs to copy"
    fi

    mkdir -p "$ASSETS_DIR/audio"

    if [ -d "assets/audio" ] && [ "$(ls -A assets/audio 2>/dev/null)" ]; then
        # Copy root-level WAVs (SFX) and any subfolders (music/ etc.)
        cp -r assets/audio/* "$ASSETS_DIR/audio/" 2>/dev/null || true
        step_info "Audio copied"
    else
        step_info "No audio to copy"
    fi

    step_done "Assets copied"

    # --- Copy scenes ---
    if [ -d "scenes" ] && [ "$(ls -A scenes/*_scene.json 2>/dev/null)" ]; then
        cp scenes/*_scene.json "$SCENES_DIR/"
        step_done "Scene files copied"
    else
        step_info "No scene files to copy"
    fi

    # Validate JSON after copying
    validate_scenes
fi

# =============================================
# USER SCRIPTS (bin/)
# =============================================
# The editor loads userScripts and playerScripts from bin/ before anything
# else, and only recompiles them there when Play is pressed. After a git pull,
# bin/ still holds the old scripts, which drop the scene's newer settings when
# a scene is opened. This rebuilds bin/ from src/ so it matches the code.

SCRIPT_BIN_DIR="bin"
SCRIPT_PACKAGES=("userScripts" "playerScripts")

if $USER_SCRIPTS; then
    echo -e "${COLOR_YELLOW}[Scripts] Rebuilding user scripts in $SCRIPT_BIN_DIR/...${COLOR_RESET}"
    SCRIPT_FILES=()
    for pkg in "${SCRIPT_PACKAGES[@]}"; do
        rm -rf "${SCRIPT_BIN_DIR:?}/${pkg:?}"
        if [ -d "src/$pkg" ]; then
            while IFS= read -r f; do SCRIPT_FILES+=("$f"); done < <(find "src/$pkg" -maxdepth 1 -name "*.java" | sort)
        fi
    done
    if [ "${#SCRIPT_FILES[@]}" -eq 0 ]; then
        step_info "No user scripts found"
    else
        mkdir -p "$SCRIPT_BIN_DIR"
        javac -d "$SCRIPT_BIN_DIR" -cp "$CLASSES_DIR$SEP$CLASSPATH" "${SCRIPT_FILES[@]}" 2>&1 || {
            step_fail "User script compilation failed"
            exit 1
        }
        step_done "User scripts rebuilt in $SCRIPT_BIN_DIR/ (${#SCRIPT_FILES[@]} files)"
    fi
fi

# =============================================
# VALIDATE (standalone)
# =============================================

if $VALIDATE_ONLY; then
    validate_scenes
    echo ""
    echo -e "${COLOR_CYAN}Validation complete.${COLOR_RESET}"
    exit $([ "$FAIL" -eq 0 ] && echo 0 || echo 1)
fi

# =============================================
# RUN TESTS
# =============================================

if ! $SKIP_TESTS; then
    echo -e "${COLOR_YELLOW}[5/5] Running tests...${COLOR_RESET}"

    if [ ! -d "$CLASSES_DIR" ] || [ -z "$(ls -A "$CLASSES_DIR" 2>/dev/null)" ]; then
        step_fail "Build directory empty or missing. Run build without --skip-tests first."
        exit 1
    fi

    # Run tests — suppress verbose individual test lines, show only summary
    TMP_OUT=$(mktemp)
    set +e  # temporarily disable exit-on-error so we capture the exit code
    java -cp "$CLASSES_DIR$SEP$CLASSPATH" testScripts.TestRunner > "$TMP_OUT" 2>&1
    JAVA_EXIT=$?
    set -e
    # Print only the final totals line and any errors
    grep -E "(Total:|Failed: [1-9]|Error)" "$TMP_OUT" || true
    rm -f "$TMP_OUT"
    if [ "$JAVA_EXIT" -ne 0 ]; then
        step_fail "Tests failed"
        exit 1
    fi
    step_done "Tests passed"
fi

# =============================================
# SUMMARY
# =============================================

echo ""
echo "============================================"
if [ "$FAIL" -eq 0 ]; then
    echo -e "  ${COLOR_GREEN}Build completed successfully.${COLOR_RESET}"
else
    echo -e "  ${COLOR_RED}Build completed with $FAIL failure(s).${COLOR_RESET}"
fi
echo "============================================"
echo ""