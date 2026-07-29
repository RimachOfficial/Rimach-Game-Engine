package components;

import engine.GameObject;
import engine.ScriptObject;
import java.awt.Graphics2D;
import java.util.HashMap;

/**
 * A native engine component that cycles through spritesheet frames to produce
 * animations (walk, attack, idle, death, etc.).
 * <p>
 * Works in tandem with {@link SpriteComponent}: during {@link #Update(GameObject)},
 * it advances the frame timer and sets {@code sourceX / sourceY / sourceWidth / sourceHeight}
 * on the parent's {@code SpriteComponent} so that the sprite renders the correct
 * frame from the spritesheet each frame.
 * </p>
 *
 * <h3>Usage</h3>
 * <ol>
 *   <li>Attach a {@code SpriteComponent} to a GameObject and set its {@code texturePath}
 *       to the spritesheet.</li>
 *   <li>Attach an {@code AnimationComponent} to the same GameObject.</li>
 *   <li>Add {@link AnimationClip}s via {@link #addClip(AnimationClip)} or
 *       {@link #addClipFromGrid(String, int, int, int, int, int, float, boolean)}.</li>
 *   <li>Call {@link #play(String)} with the clip name to start playback.</li>
 * </ol>
 *
 * <p>Inspector fields:</p>
 * <ul>
 *   <li><b>currentClip</b> — name of the clip to play (set via inspector or script)</li>
 *   <li><b>playing</b> — whether playback is active (default true)</li>
 *   <li><b>defaultFrameDuration</b> — fallback if a clip has duration &le; 0</li>
 * </ul>
 */
public class AnimationComponent implements ScriptObject {

    // ==========================================
    // INNER CLASS — AnimationClip
    // ==========================================

    /**
     * Defines a single named animation sequence.
     * Each frame is a rectangle on the spritesheet specified by parallel arrays
     * {@code frameX[]} and {@code frameY[]} together with a uniform frame size.
     */
    public static class AnimationClip {
        /** Name of this clip (e.g. "walk", "attack"). */
        public String name;

        /** X origin of each frame on the spritesheet. */
        public int[] frameX;

        /** Y origin of each frame on the spritesheet. */
        public int[] frameY;

        /** Width of every frame in this clip (in texture pixels). */
        public int frameWidth;

        /** Height of every frame in this clip (in texture pixels). */
        public int frameHeight;

        /** Duration in seconds each frame is displayed before advancing. */
        public float frameDuration;

        /** If true, the clip restarts after the last frame. */
        public boolean loop;

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (o == null || getClass() != o.getClass()) return false;
            AnimationClip that = (AnimationClip) o;
            if (name == null ? that.name != null : !name.equals(that.name)) return false;
            if (frameWidth != that.frameWidth || frameHeight != that.frameHeight) return false;
            if (Float.compare(that.frameDuration, frameDuration) != 0) return false;
            if (loop != that.loop) return false;
            if (!java.util.Arrays.equals(frameX, that.frameX)) return false;
            return java.util.Arrays.equals(frameY, that.frameY);
        }

        @Override
        public int hashCode() {
            int result = name != null ? name.hashCode() : 0;
            result = 31 * result + frameWidth;
            result = 31 * result + frameHeight;
            result = 31 * result + (loop ? 1 : 0);
            return result;
        }

        public AnimationClip() {}

        /**
         * Full constructor.
         *
         * @param name          clip name
         * @param frameX        per-frame source X coords
         * @param frameY        per-frame source Y coords
         * @param frameWidth    uniform frame width
         * @param frameHeight   uniform frame height
         * @param frameDuration seconds per frame
         * @param loop          whether to loop
         */
        public AnimationClip(String name, int[] frameX, int[] frameY,
                             int frameWidth, int frameHeight,
                             float frameDuration, boolean loop) {
            this.name = name;
            this.frameX = frameX;
            this.frameY = frameY;
            this.frameWidth = frameWidth;
            this.frameHeight = frameHeight;
            this.frameDuration = frameDuration;
            this.loop = loop;
        }
    }

    // ==========================================
    // INSPECTOR VARIABLES
    // ==========================================

    /** Name of the clip currently being played (set via inspector or script). */
    public String currentClip = "";

    /** Whether playback is active. Defaults to true for convenience. */
    public boolean playing = true;

    /**
     * Fallback duration used when a clip's {@code frameDuration} is &le; 0.
     * Value is in seconds (e.g. 0.1 = 10 FPS).
     */
    public float defaultFrameDuration = 0.1f;

    // ==========================================
    // INTERNAL STATE (hidden from inspector)
    // ==========================================

    /** All registered animation clips, keyed by name. */
    public HashMap<String, AnimationClip> clips = new HashMap<>();

    /** Index of the current frame within the active clip. */
    private transient int currentFrameIndex = 0;

    /** Accumulated time toward the next frame switch. */
    private transient float frameTimer = 0f;

    /** Last system nano-time for computing frame delta. */
    private transient long lastNanoTime = System.nanoTime();

    /** Whether the component has run its first update (used for timer init). */
    private transient boolean hasStarted = false;

    // ==========================================
    // PUBLIC API
    // ==========================================

    /**
     * Registers an animation clip by name.
     *
     * @param clip the clip to add
     */
    public void addClip(AnimationClip clip) {
        if (clip == null || clip.name == null || clip.name.isEmpty()) return;
        if (clips == null) clips = new HashMap<>();
        clips.put(clip.name, clip);
    }

    /**
     * Returns the clip with the given name, or null if it doesn't exist.
     */
    public AnimationClip getClip(String name) {
        if (clips == null || name == null) return null;
        return clips.get(name);
    }

    /**
     * Convenience factory that builds an {@link AnimationClip} from a grid layout
     * and registers it.
     *
     * @param name          clip name
     * @param startCol      starting column (0-based) on the grid
     * @param startRow      starting row (0-based) on the grid
     * @param frameCount    number of consecutive frames to include
     * @param frameW        width of each frame
     * @param frameH        height of each frame
     * @param duration      seconds per frame
     * @param loop          whether to loop
     */
    public void addClipFromGrid(String name, int startCol, int startRow,
                                int frameCount, int frameW, int frameH,
                                float duration, boolean loop) {
        if (frameCount <= 0) return;

        int[] fx = new int[frameCount];
        int[] fy = new int[frameCount];

        for (int i = 0; i < frameCount; i++) {
            int col = startCol + i;
            int row = startRow;
            // If the column exceeds an arbitrary "per-row" count, wrap.
            // Since we don't store grid columns here, assume horizontal strips.
            // For multi-row strips, simply call addClipFromGrid per row segment.
            fx[i] = col * frameW;
            fy[i] = row * frameH;
        }

        AnimationClip clip = new AnimationClip(name, fx, fy, frameW, frameH, duration, loop);
        addClip(clip);
    }

    /**
     * Starts playing the named clip from the first frame.
     * If the clip does not exist, this is a no-op.
     *
     * @param clipName name of the clip to play
     */
    public void play(String clipName) {
        if (clips == null || !clips.containsKey(clipName)) return;
        currentClip = clipName;
        currentFrameIndex = 0;
        frameTimer = 0f;
        lastNanoTime = System.nanoTime(); // Reset timer reference to avoid delta spike across pauses
        playing = true;
    }

    /** Stops playback. The current frame will remain visible. */
    public void stop() {
        playing = false;
    }

    /** Returns true if animation playback is currently active. */
    public boolean isPlaying() {
        return playing;
    }

    /**
     * Returns the names of all registered clips, or an empty array if none.
     * Used by the editor inspector to populate the clip selector dropdown.
     */
    public String[] getClipNames() {
        if (clips == null || clips.isEmpty()) return new String[0];
        return clips.keySet().toArray(new String[0]);
    }

    /**
     * Returns the current frame index within the active clip.
     * Used by the editor inspector to update the frame label.
     */
    public int getCurrentFrameIndex() {
        return currentFrameIndex;
    }

    // ==========================================
    // ScriptObject IMPLEMENTATION
    // ==========================================

    /**
     * Runs with a negative execution order so it updates <em>before</em>
     * {@link SpriteComponent#Render(Graphics2D, GameObject)} each frame.
     */
    @Override
    public int getExecutionOrder() {
        return -10;
    }

    @Override
    public void Update(GameObject parent) {
        // Guard: must be playing and have a valid clip selected
        if (!playing || currentClip == null || currentClip.isEmpty()) return;

        // Lazy init: ensure clips map exists
        if (clips == null) clips = new HashMap<>();

        AnimationClip clip = clips.get(currentClip);
        if (clip == null) return;

        // Guard against empty frame arrays
        if (clip.frameX == null || clip.frameY == null ||
            clip.frameX.length == 0 || clip.frameY.length == 0) return;

        // --- Compute delta time ---
        long now = System.nanoTime();
        if (!hasStarted) {
            hasStarted = true;
            lastNanoTime = now;
        }
        float delta = (now - lastNanoTime) / 1_000_000_000f;
        lastNanoTime = now;

        // Clamp delta to avoid huge jumps after pauses
        if (delta > 0.25f) delta = 0.25f;

        // --- Advance frame timer ---
        float duration = clip.frameDuration > 0f ? clip.frameDuration : defaultFrameDuration;
        if (duration <= 0f) duration = 0.1f; // absolute fallback

        frameTimer += delta;

        while (frameTimer >= duration) {
            frameTimer -= duration; // accumulate remainder
            currentFrameIndex++;

            if (currentFrameIndex >= clip.frameX.length) {
                if (clip.loop) {
                    currentFrameIndex = 0;
                } else {
                    // Non-looping: hold on last frame and stop
                    currentFrameIndex = clip.frameX.length - 1;
                    playing = false;
                    break;
                }
            }
        }

        // --- Apply source rect to SpriteComponent ---
        applyFrameToSprite(parent, clip);
    }

    /**
     * Sets the current frame's source rectangle on the parent's SpriteComponent.
     */
    private void applyFrameToSprite(GameObject parent, AnimationClip clip) {
        SpriteComponent sprite = parent.GetComponent(SpriteComponent.class);
        if (sprite == null) return;

        if (currentFrameIndex < clip.frameX.length && currentFrameIndex < clip.frameY.length) {
            sprite.sourceX = clip.frameX[currentFrameIndex];
            sprite.sourceY = clip.frameY[currentFrameIndex];
            sprite.sourceWidth = clip.frameWidth;
            sprite.sourceHeight = clip.frameHeight;
        }
    }

    @Override
    public void Render(Graphics2D g2, GameObject parent) {
        // No custom rendering needed — SpriteComponent handles that
    }

    @Override
    public void EarlyUpdate(GameObject parent) {
        // Not needed
    }

    @Override
    public void LateUpdate(GameObject parent) {
        // Not needed
    }

    @Override
    public void FixedUpdate(GameObject parent) {
        // Not needed
    }
}