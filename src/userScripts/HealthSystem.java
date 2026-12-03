package userScripts;

import engine.EngineContext;
import engine.GameObject;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * Reusable Health System Script
 * 
 * Attach this script to any GameObject that needs health (player, enemies, breakables).
 * Other scripts can interact with it via SendMessage:
 * 
 * <pre>{@code
 * // Deal damage (clips health, triggers invincibility if configured)
 * parent.SendMessage("TakeDamage", 10);
 * 
 * // Heal (restores health without triggering invincibility)
 * parent.SendMessage("Heal", 5);
 * 
 * // Check health state
 * // (read the HealthSystem component directly)
 * HealthSystem hs = parent.GetComponent(HealthSystem.class);
 * if (hs != null && !hs.isAlive()) { ... }
 * }</pre>
 * 
 * DEMO 1: TakeDamage(int) — called via SendMessage, reduces health
 * DEMO 2: Heal(int)       — called via SendMessage, restores health
 * DEMO 3: OnDeath()       — automatic callback when health reaches 0
 * DEMO 4: Invincibility frames — flash effect after taking damage
 */
public class HealthSystem implements ScriptObject, engine.net.ServerReplicated {

    /** Draw the "current / max" numbers over the health bar. */
    public boolean showDebug = true;

    /** Draw the health bar above the object. */
    public boolean showBar = true;

    @Override
    public String debugState() {
        return "Health[current=" + currentHealth + "/" + maxHealth + "]";
    }

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================
    public int maxHealth = 100;
    
    /** How long invincibility lasts after taking damage (seconds). Set to 0 to disable. */
    public float invincibilityDuration = 0.5f;
    
    /** RGB flash color during invincibility frames. */
    public String flashHexColor = "#FF0000";

    /** How hard the screen shakes when this object is hurt (0 = not at all). */
    public float shakeOnHit = 0f;

    /** Horizontal offset for the health bar UI. */
    public int uiOffsetX = 0;

    /** Vertical offset for the health bar UI. */
    public int uiOffsetY = 0;

    // ==========================================
    // RUNTIME STATE (transient — not serialized)
    // ==========================================
    /** Current health. Synced over network via SyncSerializer. */
    public int currentHealth;

    /** True if this entity has died (health <= 0). Synced over network. */
    public boolean isDead = false;

    private transient boolean invincible = false;
    private transient float flashTimer = 0f;
    private transient boolean flashOn = false;

    @Override
    public void EarlyUpdate(GameObject parent) {
        // Initialize health on first frame (only if not dead)
        if (!isDead && currentHealth == 0 && maxHealth > 0) {
            currentHealth = maxHealth;
        }

        // Update invincibility flash effect using the actual frame delta
        if (flashTimer > 0f) {
            flashTimer -= EngineContext.getDeltaSec();
            flashOn = !flashOn;
            if (flashTimer <= 0f) {
                flashTimer = 0f;
                flashOn = false;
                invincible = false;
            }
        }
    }

    @Override
    public void Update(GameObject parent) {
        // HealthSystem itself does not need per-frame logic beyond invincibility.
        // Use TakeDamage() / Heal() via SendMessage.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // --- Flash effect during invincibility frames I WANT TO UPDATE IT IN THE FUTURE TO CHANGE COLOR OF THE SPRITES---
        /* 
        if (flashOn) {
            Color flashColor;
            try {
                flashColor = Color.decode(flashHexColor);
            } catch (NumberFormatException e) {
                flashColor = Color.RED;
            }
            g2.setColor(new Color(flashColor.getRed(), flashColor.getGreen(), flashColor.getBlue(), 120));
            g2.fillRect(
                parent.getGameObject_XPos() - 5,
                parent.getGameObject_YPos() - 5,
                60, 60
            );
        }
            */

        // --- Draw health bar above the object ---
        if (!showBar) return;
        int barWidth = 50;
        int barHeight = 6;
        int barX = parent.getGameObject_XPos() + uiOffsetX;
        int barY = parent.getGameObject_YPos() - 15 + uiOffsetY;
        float healthPercent = (float) currentHealth / maxHealth;

        // Background (dark red)
        g2.setColor(new Color(80, 0, 0));
        g2.fillRect(barX, barY, barWidth, barHeight);

        // Foreground (green → yellow → red based on health)
        if (healthPercent > 0.5f) {
            g2.setColor(Color.GREEN);
        } else if (healthPercent > 0.25f) {
            g2.setColor(Color.YELLOW);
        } else {
            g2.setColor(Color.RED);
        }
        g2.fillRect(barX, barY, (int) (barWidth * healthPercent), barHeight);

        // Border
        g2.setColor(Color.BLACK);
        g2.drawRect(barX, barY, barWidth, barHeight);

        // Health text
        if (showDebug) {
            g2.setColor(Color.WHITE);
            g2.drawString(currentHealth + " / " + maxHealth, barX, barY - 2);
        }
    }

    // ==========================================
    // PUBLIC API — Called via SendMessage
    // ==========================================

    /**
     * Reduces health by the given amount.
     * Call via: {@code parent.SendMessage("TakeDamage", 10)}
     * 
     * DEMO 1: Damage with invincibility frames.
     */
    public void TakeDamage(int amount) {
        if (!isAlive()) return;           // Already dead
        if (invincible) return;           // Invincibility frames active

        currentHealth = Math.max(0, currentHealth - amount);
        main.ConsolePanel.writeLine("HealthSystem: Took " + amount + " damage. HP: " + currentHealth + "/" + maxHealth);
        if (shakeOnHit > 0f) engine.ScreenShake.shake(shakeOnHit, 0.25f);

        // Trigger invincibility frames
        if (invincibilityDuration > 0f && isAlive()) {
            invincible = true;
            flashTimer = invincibilityDuration;
        }

        // DEMO 3: Check for death
        if (!isAlive()) {
            OnDeath();
        }
    }

    /**
     * Restores health by the given amount (does not exceed maxHealth).
     * Call via: {@code parent.SendMessage("Heal", 5)}
     * 
     * DEMO 2: Healing.
     */
    public void Heal(int amount) {
        if (!isAlive()) return; // Can't heal the dead
        currentHealth = Math.min(maxHealth, currentHealth + amount);
        main.ConsolePanel.writeLine("HealthSystem: Healed " + amount + ". HP: " + currentHealth + "/" + maxHealth);
    }

    /**
     * Returns true if the object is still alive (health > 0).
     */
    public boolean isAlive() {
        return currentHealth > 0;
    }

    /**
     * Revives a dead object back to full health and clears all runtime
     * death/invincibility state. Used by NightManager's spawn pool to
     * re-deploy pooled zombies each night.
     */
    public void Revive() {
        isDead = false;
        invincible = false;
        flashTimer = 0f;
        flashOn = false;
        currentHealth = maxHealth;
    }

    // ==========================================
    // PRIVATE HELPERS
    // ==========================================

    /**
     * Called when health reaches 0.
     * 
     * DEMO 3: Death behavior — could be overridden or extended via SendMessage.
     */
    private void OnDeath() {
        isDead = true;
        main.ConsolePanel.writeLine("HealthSystem: Object has died!");
        // Future: play death animation, spawn particles, etc.
        // For now, the object stays in the scene but marked as inactive.
        // parent.setActive(false); // Uncomment to disable on death
    }

    // ==========================================
    // NETWORK SYNCHRONIZATION
    // ==========================================

    /**
     * Custom sync: only transmit {@link #currentHealth} and {@link #isDead}
     * — the runtime-changing fields. All other public fields are inspector
     * constants that should NOT be overwritten by COMPONENT_STATE packets.
     */
    @Override
    public void writeSyncData(engine.net.PacketBuffer buf) {
        buf.writeInt(currentHealth);
        buf.writeByte(isDead ? (byte) 1 : (byte) 0);
    }

    @Override
    public void readSyncData(engine.net.PacketBuffer buf) {
        this.currentHealth = buf.readInt();
        this.isDead = buf.readByte() != 0;
    }

    @Override
    public int getExecutionOrder() { return -5; }  // Run early so other scripts see updated health

    @Override
    public int getRenderOrder() { return 10; }     // Render on top (health bar above objects)
}