package userScripts;

import engine.EngineContext;
import engine.GameObject;
import engine.ScriptObject;
import java.awt.Color;
import java.awt.Graphics2D;

/**
 * Server-authoritative quest/story manager (Pattern A).
 * <p>
 * Pre-placed synced manager GameObject. {@link #questStage} and the derived
 * {@link #activeObjective} are auto-synced so client HUDs always render the
 * current objective. Story advances via {@code SendMessage("SetQuestStage", n)}
 * from trigger zones / item pickups.
 * </p>
 *
 * <pre>
 *   0 → Find the radio      (pick up the radio / reach the radio room)
 *   1 → Reach the crashed team
 *   2 → Light the flare
 *   3 → Call for extraction  (gates the helipad / ExtractionManager)
 * </pre>
 */
public class StoryManager implements ScriptObject {

    /** Chat box that speaks each stage's line (optional). */
    public components.UIChatBoxComponent dialogBox;

    /** What the chat box says at each quest stage, by stage number (optional). */
    public String[] stageLines = new String[0];

    /** Draw the stage and objective text at the manager's position. */
    public boolean showDebug = true;

    private transient int spokenStage = -1;

    /** The flare only calls the helicopter from this night on (1 = straight away, 2 = after the first night). */
    public int flareFromNight = 1;

    /** What the chat box says when the flare is lit too early. */
    public String tooEarlyLine = "Rescue One: Too dark to fly out there. Hold out through the night, then light the flare at first light.";

    /** Seconds a line stays on screen before the chat box hides (0 = it never hides). */
    public float boxSeconds = 0f;

    private transient float boxTimeLeft = 0f;
    private transient GameObject boxObject;

    /** Canonical objectives in stage order. */
    public static final String[] OBJECTIVES = {
        "Find the radio",
        "Reach the crashed team",
        "Light the flare",
        "Call for extraction"
    };

    // ==========================================
    // INSPECTOR VARIABLES (auto-synced)
    // ==========================================

    /** Current story stage 0..3. Synced → clients render the objective. */
    public int questStage = 0;

    /** Human-readable objective for the client HUD. Synced. */
    public String activeObjective = OBJECTIVES[0];

    /** Optional zoneId → stage mapping for direct TriggerZone wiring. */
    public String zoneRadio = "radio";
    public String zoneCrashedTeam = "crashed_team";
    public String zoneFlare = "flare";

    // ==========================================
    // MESSAGE HANDLERS
    // ==========================================

    /**
     * Called via {@code SendMessage("SetQuestStage", n)}. Only advances
     * forward (0→1→2→3) — no stage regression.
     */
    public void SetQuestStage(int n) {
        if (EngineContext.getServerNetwork() == null && EngineContext.getClientNetwork() != null) {
            return;   // client — wait for server state
        }
        if (n < 0 || n >= OBJECTIVES.length) return;
        if (n <= questStage) return;
        questStage = n;
        activeObjective = OBJECTIVES[n];
        speak();

        // Stage 3 ("Call for extraction") opens the helipad: the extraction
        // manager becomes active only once the story has reached the end-game.
        if (questStage == 3 && EngineContext.getActiveScene() != null) {
            for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
                ExtractionManager em = go.GetComponent(ExtractionManager.class);
                if (em != null) {
                    em.extractionActive = true;
                    main.ConsolePanel.writeLine("StoryManager: extraction unlocked (stage 3)");
                    break;
                }
            }
        }
    }

    /**
     * Convenience wiring: lets a TriggerZone of a given zoneId advance the
     * story without an intermediate script.
     */
    public void OnTrigger(String zoneId) {
        advanceForZone(zoneId);
    }

    /**
     * TriggerZone {@code notifyManagerObject} forward:
     * {@code OnZoneTrigger(zoneId, player)}. The player reference is unused for
     * story progress, so this just delegates to the zone→stage mapping.
     */
    public void OnZoneTrigger(String zoneId, GameObject player) {
        advanceForZone(zoneId);
    }

    private void advanceForZone(String zoneId) {
        if (zoneRadio.equals(zoneId)) {
            SetQuestStage(1);
        } else if (zoneCrashedTeam.equals(zoneId)) {
            SetQuestStage(2);
        } else if (zoneFlare.equals(zoneId)) {
            if (questStage < 3 && currentNight() < flareFromNight) {
                say(tooEarlyLine);   // the helicopter can't come yet
                return;
            }
            SetQuestStage(3);
            // M9 — flare during the endgame triggers the largest horde yet.
            // The LZ becomes the centre of attack; the countdown is synced.
            triggerFlareEndgame();
        }
    }

    /** M9 — the flare use triggers the endgame horde + countdown. */
    private void triggerFlareEndgame() {
        boolean server = EngineContext.getServerNetwork() != null
                || EngineContext.getClientNetwork() == null;
        if (!server) return;
        if (EngineContext.getActiveScene() == null) return;
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            NightManager nm = go.GetComponent(NightManager.class);
            if (nm != null) {
                nm.triggerFlareHorde();
                return;
            }
        }
    }

    private int currentNight() {
        if (EngineContext.getActiveScene() == null) return Integer.MAX_VALUE;
        for (GameObject go : EngineContext.getActiveScene().GetGameObjects()) {
            NightManager nm = go.GetComponent(NightManager.class);
            if (nm != null) return nm.currentNight;
        }
        return Integer.MAX_VALUE;   // no day/night cycle: nothing to wait for
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        if (spokenStage != questStage) speak();
        // Event-driven via SetQuestStage / OnTrigger. The chat box hides once its line has been up long enough.
        if (boxTimeLeft > 0f) {
            boxTimeLeft -= EngineContext.getDeltaSec();
            if (boxTimeLeft <= 0f && boxObject() != null) boxObject().setActive(false);
        }
    }

    @Override
    public void Update(GameObject parent) {
        // No per-frame logic.
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        if (!showDebug) return;
        int x = parent.getGameObject_XPos();
        int y = parent.getGameObject_YPos();
        g2.setColor(Color.WHITE);
        g2.drawString("Stage " + questStage, x, y);
        g2.setColor(new Color(255, 220, 120));
        g2.drawString(activeObjective, x, y + 14);
    }

    /** Says the current stage's line in the chat box, once per stage. */
    private void speak() {
        spokenStage = questStage;
        if (dialogBox == null || stageLines == null) return;
        if (questStage < 0 || questStage >= stageLines.length) return;
        String line = stageLines[questStage];
        if (line != null && !line.isEmpty()) say(line);
    }

    /** Shows a line in the chat box, and hides the box again after {@link #boxSeconds}. */
    private void say(String line) {
        if (dialogBox == null) return;
        GameObject box = boxObject();
        if (box != null) box.setActive(true);
        dialogBox.say(line);
        boxTimeLeft = boxSeconds;
    }

    /** The object the chat box sits on. */
    private GameObject boxObject() {
        if (boxObject != null || dialogBox == null || EngineContext.getActiveScene() == null) return boxObject;
        for (GameObject go : EngineContext.getActiveScene().getAllGameObjectsFlat()) {
            if (go.getGameObjectScripts().contains(dialogBox)) return boxObject = go;
        }
        return null;
    }

    @Override
    public int getExecutionOrder() { return -8; }   // Early, before trigger-processing scripts

    @Override
    public int getRenderOrder() { return 0; }
}