package demo;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.GradientPaint;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.event.KeyEvent;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;

import engine.Camera;
import engine.EngineContext;
import engine.GameObject;
import engine.InputManager;
import engine.LightSystem;
import engine.PlayStartListener;
import engine.PlayStopListener;
import engine.Scene;
import engine.SceneLoader;
import engine.ScreenShake;
import engine.ScreenSpaceRenderer;
import engine.ScriptObject;
import engine.TextureManager;

/**
 * Runs the Ember Cave demo: collect every gem, avoid the slimes, then reach
 * the portal that opens once the last gem is found.
 * <p>
 * Put it on one object in the scene (named "Game"). When play starts it finds
 * the player, gems, slimes and portal once, hands each of them this
 * controller, darkens the cave and limits the camera to the level. It also
 * draws the HUD in screen space, with icons from the demo's sprite sheet.
 * </p>
 * <p>
 * The cave itself is a {@link components.TilemapComponent} (floor layer and a
 * solid wall layer), and everything in it is a {@link components.SpriteComponent}
 * animated by an {@link components.AnimationComponent}.
 * </p>
 * Controls: WASD or arrow keys to move, Space to dash, R to restart.
 */
public class DemoGame implements ScriptObject, ScreenSpaceRenderer, PlayStartListener, PlayStopListener {

    /** Where a run stands. */
    public enum State { PLAYING, WON, LOST }

    // ==========================================
    // INSPECTOR FIELDS
    // ==========================================

    /** Name shown on the title card. */
    public String title = "EMBER CAVE";

    /** Cave brightness without lights: 0 is pitch black, 1 is daylight. */
    public float caveLight = 0.30f;

    /** Size of the level, used to keep the camera inside it. */
    public int worldWidth = 2016;
    public int worldHeight = 1280;

    /** Sprite sheet the HUD takes its heart and gem icons from (relative to the textures folder). */
    public String hudSheet = "demo/ember_cave_sprites.png";

    // ==========================================
    // RUNTIME STATE
    // ==========================================

    private transient boolean started = false;
    private transient State state = State.PLAYING;
    private transient float elapsed = 0f;
    /** Fastest win while the game runs; kept when R reloads the level. */
    private static float bestTime = -1f;
    private transient int gemsTotal = 0;
    private transient int gemsCollected = 0;

    private transient GameObject playerObj;
    private transient DemoPlayer player;
    private transient int playerStartX, playerStartY;
    private transient final List<GameObject> gems = new ArrayList<>();
    private transient final List<GameObject> slimes = new ArrayList<>();
    private transient GameObject portalObj;
    private transient DemoPortal portal;

    private transient String toast = null;
    private transient float toastTime = 0f;
    private transient float runTime = 0f;
    private transient boolean restartHeld = false;

    // ==========================================
    // SET UP
    // ==========================================

    /**
     * Finds the demo's objects in the scene and starts a run. Called once when
     * play starts; the scene's player must already exist (a PlayerSpawner
     * creates it before the first frame).
     *
     * @param scene the scene being played
     */
    public void start(Scene scene) {
        started = true;
        gems.clear();
        slimes.clear();
        playerObj = null;
        player = null;
        portalObj = null;
        portal = null;
        if (scene != null) {
            for (GameObject obj : scene.getAllGameObjectsFlat()) {
                DemoPlayer p = obj.GetComponent(DemoPlayer.class);
                if (p != null && player == null) {
                    player = p;
                    playerObj = obj;
                }
                DemoGem gem = obj.GetComponent(DemoGem.class);
                if (gem != null) {
                    gem.bind(this);
                    gems.add(obj);
                }
                DemoSlime slime = obj.GetComponent(DemoSlime.class);
                if (slime != null) {
                    slime.bind(this, obj);
                    slimes.add(obj);
                }
                DemoPortal portalScript = obj.GetComponent(DemoPortal.class);
                if (portalScript != null && portal == null) {
                    portal = portalScript;
                    portalObj = obj;
                    portal.bind(this, obj);
                }
            }
        }
        if (playerObj != null) {
            player.bind(this);
            playerStartX = playerObj.getGameObject_XPos();
            playerStartY = playerObj.getGameObject_YPos();
        }

        LightSystem.setAmbientLevel(caveLight);
        Camera cam = Camera.getCurrent();
        if (cam != null) cam.setBounds(0, 0, worldWidth, worldHeight);

        // R may still be held from restarting: only a fresh press restarts again
        InputManager input = InputManager.getCurrent();
        restartHeld = input != null && input.isKeyDown(KeyEvent.VK_R);

        beginRun();
    }

    /** Starts a new run with everything back where it began. */
    public void restart() {
        for (GameObject gemObj : gems) {
            gemObj.GetComponent(DemoGem.class).reset(gemObj);
        }
        for (GameObject slimeObj : slimes) {
            slimeObj.GetComponent(DemoSlime.class).reset(slimeObj);
        }
        if (player != null) player.reset(playerObj, playerStartX, playerStartY);
        if (portal != null) portal.close();
        beginRun();
    }

    private void beginRun() {
        gemsTotal = gems.size();
        gemsCollected = 0;
        elapsed = 0f;
        runTime = 0f;
        state = State.PLAYING;
        toast = null;
    }

    // ==========================================
    // EVENTS FROM THE OTHER DEMO SCRIPTS
    // ==========================================

    /** A gem was picked up. Opens the portal after the last one. */
    public void onGemCollected() {
        if (state != State.PLAYING) return;
        gemsCollected++;
        int left = gemsTotal - gemsCollected;
        if (left <= 0) {
            if (portal != null) portal.open();
            showToast("The portal is open! Find it.");
            ScreenShake.shake(6f, 0.35f);
        } else {
            showToast(left == 1 ? "1 gem left" : left + " gems left");
        }
    }

    /** The player stepped into the portal. Wins the run if it is open. */
    public void onPortalEntered() {
        if (state != State.PLAYING || portal == null || !portal.isOpen()) return;
        state = State.WON;
        if (bestTime < 0 || elapsed < bestTime) bestTime = elapsed;
    }

    /** The player lost their last heart. */
    public void onPlayerDefeated() {
        if (state != State.PLAYING) return;
        state = State.LOST;
        ScreenShake.shake(10f, 0.5f);
    }

    private void showToast(String text) {
        toast = text;
        toastTime = 2.2f;
    }

    // ==========================================
    // QUERIES
    // ==========================================

    public State getState() { return state; }
    public boolean isPlaying() { return state == State.PLAYING; }
    public int getGemsTotal() { return gemsTotal; }
    public int getGemsCollected() { return gemsCollected; }
    /** @return the fastest winning time this play session, or -1 before the first win */
    public float getBestTime() { return bestTime; }
    public GameObject getPlayerObject() { return playerObj; }

    // ==========================================
    // LIFECYCLE
    // ==========================================

    @Override
    public int getExecutionOrder() { return -100; }

    @Override
    public void Update(GameObject parent) {
        if (!started) start(EngineContext.getActiveScene());
        float dt = DemoTime.delta();
        runTime += dt;
        if (state == State.PLAYING) elapsed += dt;
        if (toastTime > 0) toastTime -= dt;

        InputManager input = InputManager.getCurrent();
        boolean restartDown = input != null && input.isKeyDown(KeyEvent.VK_R);
        if (restartDown && !restartHeld) startOver();
        restartHeld = restartDown;
    }

    /** R: loads the level again from its file; restarts in place if it has none. */
    private void startOver() {
        if (!SceneLoader.requestReload()) restart();
    }

    @Override
    public void onPlayStarted(Scene scene) {
        start(scene);
    }

    @Override
    public void onPlayStopped() {
        LightSystem.setAmbientLevel(1.0f);
        Camera cam = Camera.getCurrent();
        if (cam != null) cam.clearBounds();
        started = false;
    }

    // ==========================================
    // HUD
    // ==========================================

    @Override
    public void renderScreenSpace(Scene scene, Graphics2D g2, int viewX, int viewY, int viewW, int viewH) {
        if (!started) return;
        float s = Math.max(0.6f, viewH / 432f);
        Graphics2D g = (Graphics2D) g2.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            g.translate(viewX, viewY);
            g.clipRect(0, 0, viewW, viewH);

            drawTopBar(g, s, viewW);
            drawDashMeter(g, s, viewH);
            drawHints(g, s, viewW, viewH);
            drawToast(g, s, viewW, viewH);
            drawTitleCard(g, s, viewW, viewH);
            if (state != State.PLAYING) drawEndPanel(g, s, viewW, viewH);
        } finally {
            g.dispose();
        }
    }

    private void drawTopBar(Graphics2D g, float s, int viewW) {
        int pad = Math.round(10 * s);
        // Hearts
        int hearts = player != null ? player.maxHealth : 0;
        int health = player != null ? player.getHealth() : 0;
        int size = Math.round(16 * s);
        panel(g, pad - 4, pad - 4, hearts * (size + 4) + 8, size + 8, s);
        for (int i = 0; i < hearts; i++) {
            drawIcon(g, i < health ? HEART_FULL : HEART_EMPTY, pad + i * (size + 4), pad, size);
        }
        // Gems
        String gemText = gemsCollected + " / " + gemsTotal;
        g.setFont(font(15, s));
        FontMetrics fm = g.getFontMetrics();
        int gemW = size + 8 + fm.stringWidth(gemText);
        int gx = viewW / 2 - gemW / 2;
        panel(g, gx - 8, pad - 4, gemW + 16, size + 8, s);
        drawIcon(g, GEM_ICON, gx, pad, size);
        shadowText(g, gemText, gx + size + 8, pad + size / 2 + fm.getAscent() / 2 - 2, Color.WHITE);
        // Timer
        String time = formatTime(elapsed);
        int tw = fm.stringWidth(time);
        panel(g, viewW - pad - tw - 12, pad - 4, tw + 16, size + 8, s);
        shadowText(g, time, viewW - pad - tw - 4, pad + size / 2 + fm.getAscent() / 2 - 2, new Color(0xFFE08A));
    }

    private void drawDashMeter(Graphics2D g, float s, int viewH) {
        if (player == null) return;
        int pad = Math.round(10 * s);
        int w = Math.round(90 * s), h = Math.round(8 * s);
        int y = viewH - pad - h;
        g.setFont(font(11, s));
        shadowText(g, "DASH", pad, y - Math.round(4 * s), new Color(220, 220, 230));
        g.setColor(new Color(0, 0, 0, 150));
        g.fillRoundRect(pad, y, w, h, h, h);
        float charge = player.getDashCharge();
        g.setColor(charge >= 1f ? new Color(0x6FE3FF) : new Color(0x3C7A99));
        g.fillRoundRect(pad, y, Math.round(w * Math.min(1f, charge)), h, h, h);
    }

    private void drawHints(Graphics2D g, float s, int viewW, int viewH) {
        float alpha = clamp01(1f - (runTime - 10f) / 1.5f);
        if (alpha <= 0f || state != State.PLAYING) return;
        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        g.setFont(font(12, s));
        String hint = "WASD / Arrows: move     Space: dash     R: restart";
        FontMetrics fm = g.getFontMetrics();
        int x = viewW / 2 - fm.stringWidth(hint) / 2;
        int y = viewH - Math.round(14 * s);
        panel(g, x - 10, y - fm.getAscent() - 4, fm.stringWidth(hint) + 20, fm.getHeight() + 6, s);
        shadowText(g, hint, x, y, new Color(230, 230, 240));
        g.setComposite(old);
    }

    private void drawToast(Graphics2D g, float s, int viewW, int viewH) {
        if (toast == null || toastTime <= 0 || state != State.PLAYING) return;
        float alpha = clamp01(toastTime / 0.4f);
        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        g.setFont(font(16, s).deriveFont(Font.BOLD));
        FontMetrics fm = g.getFontMetrics();
        int x = viewW / 2 - fm.stringWidth(toast) / 2;
        int y = Math.round(viewH * 0.24f);
        shadowText(g, toast, x, y, new Color(0xFFE08A));
        g.setComposite(old);
    }

    private void drawTitleCard(Graphics2D g, float s, int viewW, int viewH) {
        float alpha = runTime < 3.5f ? 1f : clamp01(1f - (runTime - 3.5f) / 1.0f);
        if (alpha <= 0f || state != State.PLAYING) return;
        Composite old = g.getComposite();
        g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        g.setFont(font(34, s).deriveFont(Font.BOLD));
        FontMetrics fm = g.getFontMetrics();
        int y = Math.round(viewH * 0.40f);
        shadowText(g, title, viewW / 2 - fm.stringWidth(title) / 2, y, new Color(0xFFB347));
        g.setFont(font(14, s));
        fm = g.getFontMetrics();
        String sub = "Collect all " + gemsTotal + " gems, then escape through the portal";
        shadowText(g, sub, viewW / 2 - fm.stringWidth(sub) / 2, y + Math.round(26 * s), Color.WHITE);
        g.setComposite(old);
    }

    private void drawEndPanel(Graphics2D g, float s, int viewW, int viewH) {
        g.setColor(new Color(0, 0, 0, 140));
        g.fillRect(0, 0, viewW, viewH);
        int w = Math.round(300 * s), h = Math.round(150 * s);
        int x = viewW / 2 - w / 2, y = viewH / 2 - h / 2;
        g.setPaint(new GradientPaint(x, y, new Color(40, 36, 58), x, y + h, new Color(20, 18, 30)));
        g.fillRoundRect(x, y, w, h, Math.round(18 * s), Math.round(18 * s));
        boolean won = state == State.WON;
        g.setColor(won ? new Color(0x7CF7FF) : new Color(0xFF6B6B));
        g.setStroke(new BasicStroke(2f * s));
        g.drawRoundRect(x, y, w, h, Math.round(18 * s), Math.round(18 * s));

        g.setFont(font(26, s).deriveFont(Font.BOLD));
        FontMetrics fm = g.getFontMetrics();
        String head = won ? "YOU ESCAPED!" : "THE CAVE GOT YOU";
        shadowText(g, head, viewW / 2 - fm.stringWidth(head) / 2, y + Math.round(42 * s), g.getColor());

        g.setFont(font(14, s));
        fm = g.getFontMetrics();
        String line1 = won ? "Time " + formatTime(elapsed) + (bestTime == elapsed ? "  (best!)" : "   Best " + formatTime(bestTime))
                           : "Gems " + gemsCollected + " / " + gemsTotal + "   Time " + formatTime(elapsed);
        shadowText(g, line1, viewW / 2 - fm.stringWidth(line1) / 2, y + Math.round(80 * s), Color.WHITE);
        String line2 = "Press R to play again";
        float pulse = 0.6f + 0.4f * (float) Math.sin(runTime * 4f);
        shadowText(g, line2, viewW / 2 - fm.stringWidth(line2) / 2, y + Math.round(118 * s),
            new Color(1f, 0.88f, 0.54f, pulse));
    }

    // ==========================================
    // DRAWING HELPERS
    // ==========================================

    /** Where the HUD icons sit on {@link #hudSheet}: x, y, size in pixels. */
    private static final int[] HEART_FULL = {128, 32, 32};
    private static final int[] HEART_EMPTY = {160, 32, 32};
    private static final int[] GEM_ICON = {192, 32, 32};

    /** Draws one icon from the HUD sprite sheet into the box (x, y, size). */
    private void drawIcon(Graphics2D g, int[] frame, int x, int y, int size) {
        BufferedImage sheet = TextureManager.getOrLoadTexture(hudSheet);
        if (sheet == null) return;
        g.drawImage(sheet, x, y, x + size, y + size,
            frame[0], frame[1], frame[0] + frame[2], frame[1] + frame[2], null);
    }

    private static Font font(float size, float scale) {
        return new Font(Font.SANS_SERIF, Font.PLAIN, Math.max(9, Math.round(size * scale)));
    }

    private static void panel(Graphics2D g, int x, int y, int w, int h, float s) {
        g.setColor(new Color(10, 10, 18, 150));
        g.fillRoundRect(x, y, w, h, Math.round(10 * s), Math.round(10 * s));
    }

    private static void shadowText(Graphics2D g, String text, int x, int y, Color color) {
        g.setColor(new Color(0, 0, 0, Math.min(200, color.getAlpha())));
        g.drawString(text, x + 1, y + 1);
        g.setColor(color);
        g.drawString(text, x, y);
    }

    static String formatTime(float seconds) {
        if (seconds < 0) return "--:--.-";
        int total = (int) seconds;
        int tenths = (int) ((seconds - total) * 10);
        return String.format("%02d:%02d.%d", total / 60, total % 60, tenths);
    }

    private static float clamp01(float v) {
        return v < 0 ? 0 : (v > 1 ? 1 : v);
    }
}
