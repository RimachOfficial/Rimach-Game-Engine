package userScripts;

import engine.EngineContext;
import engine.GameObject;
import engine.Scene;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * Story-gated exit pad from the survival map to the military base (STEP 9).
 * <p>
 * Attach to an exit-pad GameObject together with a {@link TriggerZone} whose
 * {@code notifyManagerObject} points back at this GameObject. When the player
 * walks onto the pad the zone forwards {@code OnZoneTrigger(zoneId, player)}.
 * This script only opens the transition once {@link StoryManager#questStage}
 * reaches stage 3 ("Call for extraction" = stage 4 in 1-based terms) — exactly
 * the "pad TriggerZone that calls the SceneSwitcher loadNextScene-equivalent
 * when StoryManager reaches stage 4" from guide.md STEP 9.
 * </p>
 *
 * <p>
 * Server-authoritative: on the server the pad actually invokes
 * {@link Scene#loadScene(String)} and re-initialises {@link EngineContext} —
 * the same mechanism {@link SceneSwitcher#loadNextScene()} uses. If a
 * {@link SceneSwitcher} component is attached to this GameObject its
 * {@code targetScenePath} is honoured first; otherwise {@link #targetScenePath}
 * is used.
 * </p>
 */
public class SurvivalExitPad implements ScriptObject {

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced)
    // ==========================================

    /** ZoneId of the pad's TriggerZone (must match on both scripts). */
    public String zoneId = "exit_pad";

    /** Minimum StoryManager questStage required to open the transition. */
    public int requiredStage = 3;

    /** Fallback target scene if no SceneSwitcher component is attached. */
    public String targetScenePath = "scenes/militarybase_scene.json";

    /** True once the pad has fired (players may re-enter without re-trigger). */
    public boolean used = false;

    /** If true, the 50% extraction threshold must be met before the exit pad
     *  opens (M9). Below threshold → operational-loss ending instead. */
    public boolean requireExtractionThreshold = true;

    // ==========================================
    // MESSAGE HANDLERS (TriggerZone integration)
    // ==========================================

    public void OnTrigger(String zoneId) {
        tryTransition(zoneId, null);
    }

    public void OnZoneTrigger(String zoneId, GameObject player) {
        tryTransition(zoneId, player);
    }

    private void tryTransition(String zoneId, GameObject player) {
        if (used) return;
        if (!this.zoneId.equals(zoneId)) return;
        // Server-authoritative (or standalone, where there is no network).
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;

        // Story gate: extraction must be callable first.
        StoryManager story = null;
        if (EngineContext.getActiveScene() != null) {
            for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
                story = go.GetComponent(StoryManager.class);
                if (story != null) break;
            }
        }
        if (story == null || story.questStage < requiredStage) return;

        // ==========================================
        // M9 — extraction-threshold gate
        // ==========================================
        // Per the design doc: ≥50% of the team must have boarded/proceeded to
        // the military base. Below that the exit pad is an OPERATIONAL LOSS.
        if (requireExtractionThreshold && !thresholdMet()) {
            ExtractionManager em = findExtractionManager();
            if (em != null) {
                em.onExtractionFailed();
            }
            main.ConsolePanel.writeLine("SurvivalExitPad: extraction threshold NOT met — operational loss.");
            return;
        }
        if (requireExtractionThreshold) {
            main.ConsolePanel.writeLine("SurvivalExitPad: extraction threshold met — proceeding to military base.");
        }

        main.ConsolePanel.writeLine("SurvivalExitPad: story stage " + story.questStage +
                " >= " + requiredStage + " — loading " + targetScenePath);

        // Prefer a SceneSwitcher component if the author attached one.
        SceneSwitcher sw = player != null
                ? player.GetComponent(SceneSwitcher.class)
                : (EngineContext.getActiveScene() != null
                        ? findSceneSwitcher()
                        : null);
        if (sw != null && sw.targetScenePath != null && !sw.targetScenePath.isEmpty()) {
            sw.loadNextScene();
        } else {
            Scene loaded = Scene.loadScene(targetScenePath);
            if (loaded != null) {
                EngineContext.initialize(EngineContext.getCollisionSystem(), loaded);
            } else {
                main.ConsolePanel.writeLine("SurvivalExitPad: FAILED to load " + targetScenePath);
                return;
            }
        }
        used = true;
    }

    /** Finds the ExtractionManager and checks its boardedCount against the 50% threshold. */
    private boolean thresholdMet() {
        ExtractionManager em = findExtractionManager();
        if (em == null) return false;
        int total = Math.max(1, em.totalPlayers);
        int required = (int) Math.ceil(total * em.extractionThreshold);
        return em.boardedCount >= required;
    }

    private ExtractionManager findExtractionManager() {
        if (EngineContext.getActiveScene() == null) return null;
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            ExtractionManager em = go.GetComponent(ExtractionManager.class);
            if (em != null) return em;
        }
        return null;
    }

    private SceneSwitcher findSceneSwitcher() {
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            SceneSwitcher sw = go.GetComponent(SceneSwitcher.class);
            if (sw != null) return sw;
        }
        return null;
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        // Event-driven via OnZoneTrigger.
    }

    @Override
    public void Update(GameObject parent) {
        // No per-frame logic.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        boolean open = isStoryReady();
        g2.setColor(open ? new Color(0, 255, 136, 160) : new Color(160, 160, 160, 160));
        g2.fillOval(x - 25, y - 25, 50, 50);
        g2.setColor(Color.WHITE);
        g2.drawString(open ? "EXIT OPEN" : "EXIT (locked)", x - 30, y - 32);
    }

    private boolean isStoryReady() {
        if (EngineContext.getActiveScene() == null) return false;
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            StoryManager story = go.GetComponent(StoryManager.class);
            if (story != null) return story.questStage >= requiredStage;
        }
        return false;
    }

    @Override
    public int getExecutionOrder() { return 7; }   // After StoryManager (-8) + zones (5)

    @Override
    public int getRenderOrder() { return 2; }
}