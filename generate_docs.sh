#!/bin/bash
# =============================================
# Rimach Engine — Documentation Generator
# =============================================
# Generates HTML Javadoc for all public APIs
# and copies example scripts for reference.
# =============================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"

DOCS_DIR="docs/api"
CLASSPATH="lib/gson-2.14.0.jar"
SOURCES="src/engine src/components src/main"
SUBPACKAGES="engine components main"

echo ""
echo "============================================"
echo "  Rimach Engine — Documentation Generator"
echo "============================================"
echo ""

# Check if javadoc is available
if ! command -v javadoc &>/dev/null; then
    echo "ERROR: javadoc not found — is JDK 17+ installed?"
    exit 1
fi

# Create output directory
mkdir -p "$DOCS_DIR"

# Generate Javadoc
echo "Generating HTML documentation..."
echo "  Source paths: $SOURCES"
echo "  Subpackages:  $SUBPACKAGES"
echo "  Output dir:   $DOCS_DIR"
echo ""

javadoc \
    -d "$DOCS_DIR" \
    -sourcepath "$SOURCES" \
    -subpackages "$SUBPACKAGES" \
    -cp "$CLASSPATH" \
    -windowtitle "Rimach Engine API" \
    -doctitle "Rimach Game Engine — API Reference" \
    -header "Rimach Engine v1.0" \
    -footer "Rimach Engine — API Reference" \
    -link "https://docs.oracle.com/en/java/javase/17/docs/api/" \
    -quiet \
    2>&1

if [ $? -eq 0 ]; then
    echo ""
    echo "============================================"
    echo "[OK] Documentation generated in $DOCS_DIR/"
    echo "  Open docs/api/index.html in your browser."
    echo "============================================"
else
    echo ""
    echo "[WARN] Javadoc generation had warnings."
    echo "  Output is still available in $DOCS_DIR/"
    echo "============================================"
fi