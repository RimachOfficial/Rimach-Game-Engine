#!/bin/bash
# =============================================
# Rimach Engine — Test Script
# =============================================
# Usage:
#   ./test.sh               # Build + run tests
#   ./test.sh --test-only   # Skip build, only run tests
#   ./test.sh --clean       # Clean build first, then build + test
# =============================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

COLOR_GREEN='\033[0;32m'
COLOR_RED='\033[0;31m'
COLOR_CYAN='\033[0;36m'
COLOR_RESET='\033[0m'

echo ""
echo "============================================"
echo "  Rimach Engine — Test Script"
echo "============================================"
echo ""

# If --test-only is passed, skip build. Otherwise build first.
if [ "${1:-}" = "--test-only" ]; then
    echo -e "${COLOR_CYAN}Running tests only (skipping build)...${COLOR_RESET}"
    ./build.sh --test-only
elif [ "${1:-}" = "--clean" ]; then
    echo -e "${COLOR_CYAN}Cleaning, building, and running tests...${COLOR_RESET}"
    ./build.sh --clean --run-tests
else
    echo -e "${COLOR_CYAN}Building and running tests...${COLOR_RESET}"
    ./build.sh --run-tests
fi