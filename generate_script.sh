#!/bin/bash
# =============================================
# Rimach Engine — Script Template Generator
# =============================================
# Prompts for a script name and generates a
# boilerplate ScriptObject in src/userScripts/
# with common imports and pattern examples.
# =============================================

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
TARGET_DIR="$SCRIPT_DIR/src/userScripts"

# Colors
COLOR_GREEN='\033[0;32m'
COLOR_CYAN='\033[0;36m'
COLOR_YELLOW='\033[1;33m'
COLOR_RESET='\033[0m'

echo ""
echo "============================================"
echo "  Rimach Engine — Script Generator"
echo "============================================"
echo ""

# --- Prompt for script name ---
read -p "$(echo -e "${COLOR_CYAN}Enter script name (PascalCase, e.g. MyBehavior): ${COLOR_RESET}")" SCRIPT_NAME

if [ -z "$SCRIPT_NAME" ]; then
    echo -e "${COLOR_YELLOW}Aborted — no name entered.${COLOR_RESET}"
    exit 1
fi

# Validate PascalCase: starts with uppercase, alphanumeric only
if ! [[ "$SCRIPT_NAME" =~ ^[A-Z][a-zA-Z0-9]*$ ]]; then
    echo -e "${COLOR_YELLOW}Warning: '$SCRIPT_NAME' is not PascalCase. File will still be created, but consider using e.g. 'MyBehavior'.${COLOR_RESET}"
fi

FILE_PATH="$TARGET_DIR/$SCRIPT_NAME.java"

# Check if file already exists
if [ -f "$FILE_PATH" ]; then
    echo -e "${COLOR_YELLOW}Warning: $FILE_PATH already exists.${COLOR_RESET}"
    read -p "Overwrite? (y/N): " CONFIRM
    if [ "$CONFIRM" != "y" ] && [ "$CONFIRM" != "Y" ]; then
        echo -e "${COLOR_YELLOW}Aborted.${COLOR_RESET}"
        exit 0
    fi
fi

# --- Generate the file ---
cat > "$FILE_PATH" << JAVAEOF
package userScripts;

import components.UIColliderComponent;
import engine.GameObject;
import engine.InputManager;
import engine.MathUtils;
import engine.ScriptObject;
import engine.TimerManager;
import java.awt.Graphics2D;
import main.ConsolePanel;

/**
 * ${SCRIPT_NAME} — Auto-generated script template.
 * <p>
 * Attach this script to any GameObject via the Inspector.
 * Public fields appear in the Properties Window for live editing.
 * </p>
 *
 * <h3>Common Patterns (uncomment as needed):</h3>
 * <ul>
 *   <li><b>Collision:</b> Attach a UIColliderComponent and use CollisionSystem in FixedUpdate()</li>
 *   <li><b>Input:</b> Use InputManager.getCurrent() for keyboard/mouse state</li>
 *   <li><b>Timers:</b> Use TimerManager.delay() / TimerManager.repeat() for timed actions</li>
 *   <li><b>Object lookup:</b> Use GameObject.Find() to find objects by name</li>
 *   <li><b>Messaging:</b> Use SendMessage() to communicate between scripts</li>
 * </ul>
 *
 * <p><b>Phase order:</b> EarlyUpdate → FixedUpdate (physics/collision) → Update (gameplay) → LateUpdate (camera/UI)</p>
 *
 * <h3>Networking</h3>
 * <p>
 * This script can be networked. To sync its state across the network:
 * </p>
 * <ol>
 *   <li>Add a {@code NetworkIdentity} component to the same GameObject.</li>
 *   <li>In the scene JSON, set {@code syncOverrides} on the NetworkIdentity:
 *       {@code "userScripts.${SCRIPT_NAME}": true} to make it server-authoritative,
 *       or {@code false} for client-local.
 *   </li>
 *   <li>Public non-transient fields of primitive, String, or Color types are
 *       <b>automatically synced</b> via {@link engine.net.SyncSerializer}.</li>
 *   <li>For complex fields (e.g. {@code HashMap}), override
 *       {@link ScriptObject#writeSyncData(engine.net.PacketBuffer)} and
 *       {@link ScriptObject#readSyncData(engine.net.PacketBuffer)}.</li>
 * </ol>
 *
 * <pre>{@code
 * // Find another object in the scene
 * GameObject player = GameObject.Find("Player");
 * 
 * // Get a component from another object
 * UIColliderComponent col = parent.GetComponent(UIColliderComponent.class);
 * 
 * // ALWAYS use FixedUpdate for collision and physics
 * // (see example inside the FixedUpdate method below)
 * 
 * // Override these for custom network sync (if you have complex field types):
 * // @Override
 * // public void writeSyncData(engine.net.PacketBuffer buf) {
 * //     ScriptObject.super.writeSyncData(buf); // auto-sync primitives
 * //     // then write your custom fields
 * // }
 * // @Override
 * // public void readSyncData(engine.net.PacketBuffer buf) {
 * //     ScriptObject.super.readSyncData(buf); // auto-read primitives
 * //     // then read your custom fields
 * // }
 * }</pre>
 */
public class ${SCRIPT_NAME} implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    // Public fields appear in the Properties Window.
    // Mark runtime-only state as 'private transient'.

    /** Example inspector variable. */
    public float speed = 100f;

    /** Example string field. */
    public String targetObjectName = "Player";

    /** Runtime state — not serialized. */
    private transient float timer = 0f;

    // ==========================================
    // ScriptObject LIFECYCLE
    // ==========================================

    @Override
    public void EarlyUpdate(GameObject parent) {
        // Called first each frame.
        // Use for input polling, camera setup, etc.
        // Input example (uncomment):
        // InputManager input = InputManager.getCurrent();
        // if (input != null && input.isKeyPressed(java.awt.event.KeyEvent.VK_SPACE)) {
        //     ConsolePanel.writeLine("Space pressed!");
        // }
    }

    @Override
    public void Update(GameObject parent) {
        // Main gameplay logic — runs every frame.
        // ==========================================
        // MOVEMENT EXAMPLE
        // ==========================================
        // parent.setGameObject_XPos(parent.getGameObject_XPos() + (int) speed);

        // ==========================================
        // COLLISION EXAMPLE
        // ==========================================
        // GameObject target = GameObject.Find(targetObjectName);
        // if (target != null) {
        //     UIColliderComponent collider = parent.GetComponent(UIColliderComponent.class);
        //     if (collider != null && collider.isOverlapping(parent, target)) {
        //         ConsolePanel.writeLine("Colliding with " + targetObjectName);
        //         target.SendMessage("TakeDamage", 10);
        //     }
        // }

        // ==========================================
        // TIMER EXAMPLE
        // ==========================================
        // timer += deltaSec;  // deltaSec not available here — use FixedUpdate or manual timing
        // if (timer > 1.0f) {
        //     timer = 0f;
        //     ConsolePanel.writeLine("One second elapsed");
        // }
    }

    @Override
    public void LateUpdate(GameObject parent) {
        // Called after Update.
        // Use for camera follow, UI positioning, etc.
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        // ==========================================
        // COLLISION & PHYSICS — use FixedUpdate, NOT Update!
        // ==========================================
        // Phase order: EarlyUpdate → FixedUpdate → Update → LateUpdate
        // Colliders are registered in EarlyUpdate, then all collision
        // logic runs together in FixedUpdate.
        // 
        // MOVEMENT WITH COLLISION EXAMPLE:
        // engine.CollisionSystem cs = engine.EngineContext.getCollisionSystem();
        // if (cs != null) {
        //     cs.moveAndCollide(parent, dx, dy);
        //     List<GameObject> overlapping = cs.getOverlapping(parent);
        //     for (GameObject other : overlapping) {
        //         if (other == parent) continue;
        //         ConsolePanel.writeLine("Hit: " + other.Get_GameObjectName());
        //         other.SendMessage("TakeDamage", 10);
        //     }
        // }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // Custom rendering.
        // Example: draw a label above the object
        // g2.setColor(java.awt.Color.CYAN);
        // g2.drawString("${SCRIPT_NAME}", 
        //     parent.getGameObject_XPos() - 20, 
        //     parent.getGameObject_YPos() - 10);
    }

    // ==========================================
    // EXECUTION ORDER
    // ==========================================

    @Override
    public int getExecutionOrder() { return 0; }

    @Override
    public int getRenderOrder() { return 0; }
}
JAVAEOF

echo ""
echo -e "${COLOR_GREEN}[OK] Script created: $FILE_PATH${COLOR_RESET}"
echo ""
echo "Next steps:"
echo "  1. Open the script in your editor"
echo "  2. Uncomment the patterns you need"
echo "  3. Save and press Play in the engine to hot-reload"
echo ""