package engine;

import java.lang.reflect.Method;
import java.util.ArrayList;

/**
 * Represents a single object in the game scene.
 * <p>
 * GameObjects form a hierarchy (parent-child), can have multiple scripts
 * (ScriptObject implementations) attached, and can be found by name via
 * the static {@link #Find(String)} helper method.
 */
public class GameObject {
    private int x, y;
    private String Name;
    private int renderLayer = 0;
    private transient boolean renderLayerDirty = true; // Dirty flag for render sorting
    
    /**
     * Whether this GameObject is active. An inactive object, and every child
     * under it, is not updated, drawn, collided or lit.
     */
    private boolean active = true;

    /**
     * Whether this object survives a scene load, like Unity's
     * {@code DontDestroyOnLoad}. Only top-level objects are kept; their
     * children come with them. See {@link SceneLoader#keepOnLoad(GameObject)}.
     */
    private boolean keepOnLoad = false;
    
    /**
     * Tracks whether setGameObject_XPos/YPos was called externally since the last time
     * FollowParentTransform checked it. Used by FollowParentTransform to automatically
     * recalculate its offset when a script manually moves a child GameObject.
     */
    private transient boolean positionChanged = false;
    
    /** Cached sorted render scripts list — rebuilt on dirty. */
    private transient ArrayList<ScriptObject> sortedRenderScriptsCache = null;
    
    /** Dirty flag for the sorted render scripts cache. */
    private transient boolean renderScriptsDirty = true;

    /** Scripts sorted by execution order, or null when it must be rebuilt. */
    private transient ArrayList<ScriptObject> sortedUpdateScriptsCache = null;
    
    private transient GameObject parent = null; 
    private java.util.ArrayList<GameObject> children = new java.util.ArrayList<>();
    
    private ArrayList<ScriptObject> scripts = new ArrayList<>();
    
    /** Incremented on every Add_Script / Remove_Script so external code can detect stale field caches. */
    private transient int scriptVersion = 0;
    
    public int getScriptVersion() { return scriptVersion; }
    
    public GameObject(int xPos, int yPos, String ObjectName) {
        this.x = xPos;
        this.y = yPos;
        this.Name = ObjectName;
    }
    
    /**
     * Attaches a ScriptObject to this GameObject.
     * Enforces a maximum of one instance per class for native components.
     * 
     * @param script The ScriptObject to attach.
     */
    public void Add_Script(ScriptObject script) {
        // Enforce uniqueness if the script belongs to the native 'components' package
        if (script.getClass().getPackage() != null && 
            script.getClass().getPackage().getName().equals("components")) {
            
            if (GetComponent(script.getClass()) != null) {
                System.out.println("Engine Warning: Component of type " + 
                                   script.getClass().getSimpleName() + 
                                   " is already attached to " + this.Name + ".");
                return; 
            }
        }
        
        scripts.add(script);
        onScriptsChanged();
    }
    
    public void Remove_Script(ScriptObject script) {
        scripts.remove(script);
        onScriptsChanged();
    }

    private void onScriptsChanged() {
        renderScriptsDirty = true;
        sortedUpdateScriptsCache = null;
        scriptVersion++;
    }
    
    /** Whether a script of this object runs this frame (not paused). */
    private boolean runs(ScriptObject s) {
        return !EngineContext.isGamePaused() || s.runsWhilePaused();
    }

    /**
     * Returns this object's scripts sorted by execution order (lowest first, ties
     * in the order they were added). Cached until a script is added or removed;
     * each rebuild makes a new list, so a phase can add or remove scripts safely.
     */
    private ArrayList<ScriptObject> getSortedUpdateScripts() {
        if (sortedUpdateScriptsCache == null) {
            ArrayList<ScriptObject> sorted = new ArrayList<>(scripts);
            sorted.sort(java.util.Comparator.comparingInt(ScriptObject::getExecutionOrder));
            sortedUpdateScriptsCache = sorted;
        }
        return sortedUpdateScriptsCache;
    }

    /**
     * Runs FixedUpdate → Update → LateUpdate on this object and all descendants
     * in a single recursive pass. EarlyUpdate is NOT included — it must run as
     * a separate global pass first to ensure all colliders are registered before
     * any FixedUpdate queries collision.
     * <p>
     * This reduces from 4 separate per-phase sweeps to 2 (EarlyUpdate + combined),
     * halving recursion overhead.
     * </p>
     * <p>
     * Each phase runs this object's scripts by {@link ScriptObject#getExecutionOrder()}.
     * </p>
     */
    public void runCombinedPhases() {
        if (!active) return; // an inactive object and everything under it sleeps
        for (ScriptObject s : getSortedUpdateScripts()) {
            if (runs(s)) {
                s.FixedUpdate(this);
            }
        }
        for (ScriptObject s : getSortedUpdateScripts()) {
            if (runs(s)) {
                s.Update(this);
            }
        }
        for (ScriptObject s : getSortedUpdateScripts()) {
            if (runs(s)) {
                s.LateUpdate(this);
            }
        }
        for (GameObject child : this.children) {
            child.runCombinedPhases();
        }
    }

    /**
     * Runs all 4 lifecycle phases (EarlyUpdate → Update → FixedUpdate → LateUpdate)
     * on this object and its children, in the legacy interleaved manner.
     * <p>
     * <b>Deprecated:</b> Use {@link #runAllPhases()} instead, which runs
     * all phases in a single recursive pass.
     * </p>
     */
    @Deprecated
    public void UpdateEachScriptTheGameObjectHas() {
        runPhaseEarlyUpdate();
        runPhaseUpdate();
        runPhaseFixedUpdate();
        runPhaseLateUpdate();
    }

    // ==========================================
    // PER-PHASE SWEEP METHODS
    // ==========================================

    /** Runs EarlyUpdate on this object and all descendants. */
    public void runPhaseEarlyUpdate() {
        if (!active) return; // an inactive object and everything under it sleeps
        for (ScriptObject s : getSortedUpdateScripts()) {
            if (runs(s)) {
                s.EarlyUpdate(this);
            }
        }
        for (GameObject child : this.children) {
            child.runPhaseEarlyUpdate();
        }
    }

    /** Runs Update on this object and all descendants. */
    public void runPhaseUpdate() {
        if (!active) return; // an inactive object and everything under it sleeps
        for (ScriptObject s : getSortedUpdateScripts()) {
            if (runs(s)) {
                s.Update(this);
            }
        }
        for (GameObject child : this.children) {
            child.runPhaseUpdate();
        }
    }

    /** Runs LateUpdate on this object and all descendants. */
    public void runPhaseLateUpdate() {
        if (!active) return; // an inactive object and everything under it sleeps
        for (ScriptObject s : getSortedUpdateScripts()) {
            if (runs(s)) {
                s.LateUpdate(this);
            }
        }
        for (GameObject child : this.children) {
            child.runPhaseLateUpdate();
        }
    }

    /** Runs FixedUpdate on this object and all descendants. */
    public void runPhaseFixedUpdate() {
        if (!active) return; // an inactive object and everything under it sleeps
        for (ScriptObject s : getSortedUpdateScripts()) {
            if (runs(s)) {
                s.FixedUpdate(this);
            }
        }
        for (GameObject child : this.children) {
            child.runPhaseFixedUpdate();
        }
    }

    /**
     * Renders all scripts in insertion order.
     * <p>
     * <b>Note:</b> Sorting by render order is now done once per frame at the
     * {@link ParallelRenderer} level. This method simply iterates the raw
     * script list. Use {@link ScriptObject#getRenderOrder()} for per-component
     * ordering if needed.
     * </p>
     */
    /**
     * Returns scripts sorted by render order, using a cached list that is
     * rebuilt only when the script list changes (dirty flag). Eliminates
     * per-frame ArrayList allocation + sort for each object.
     */
    public ArrayList<ScriptObject> getSortedRenderScripts() {
        if (renderScriptsDirty || sortedRenderScriptsCache == null) {
            sortedRenderScriptsCache = new ArrayList<>(scripts);
            sortedRenderScriptsCache.sort(java.util.Comparator.comparingInt(ScriptObject::getRenderOrder));
            renderScriptsDirty = false;
        }
        return sortedRenderScriptsCache;
    }

    public void RenderEachScriptTheGameObjectHas(java.awt.Graphics2D g2) {
        for (ScriptObject s : this.scripts) {
            s.Render(g2, this);
        }

        for (GameObject child : this.children) {
            child.RenderEachScriptTheGameObjectHas(g2);
        }
    }
    
    public String Get_GameObjectName() {
        return Name;
    }
    
    public void Set_GameObjectName(String newName) {
        this.Name = newName;
    }
    
    public ArrayList<ScriptObject> getGameObjectScripts() {
        return this.scripts;
    }
    
    public GameObject getParent() { 
        return parent; 
    }
    
    public void setParent(GameObject parent) { 
        this.parent = parent; 
    }
    
    public java.util.ArrayList<GameObject> getChildren() { 
        return children; 
    }
    
    public void addChild(GameObject child) {
        child.setParent(this);
        this.children.add(child);
    }

    public void removeChild(GameObject child) {
        child.setParent(null);
        this.children.remove(child);
    }
    
    public int getGameObject_XPos() {
        return x;       
    }
    
    public int getGameObject_YPos() {
        return y;
    }
    
    public void setGameObject_XPos(int posX) {
        if (x != posX) {
            x = posX;
            this.positionChanged = true;
        }
    }
    
    public void setGameObject_YPos(int posY) {
        if (y != posY) {
            y = posY;
            this.positionChanged = true;
        }
    }
    
    /**
     * Returns true if the position was changed externally since the last clear.
     * Used by FollowParentTransform to auto-recalculate its offset.
     */
    public boolean isPositionChanged() {
        return positionChanged;
    }
    
    /**
     * Clears the position-changed flag. Called by FollowParentTransform after
     * recalculating the offset.
     */
    public void clearPositionChanged() {
        this.positionChanged = false;
    }
    
    /**
     * Searches this GameObject for a specific script class and returns it.
     * 
     * @param scriptClass The class type to search for.
     * @return The instance of the script if found, otherwise null.
     */
    public <T extends ScriptObject> T GetComponent(Class<T> scriptClass) {
        for (ScriptObject script : this.scripts) {
            if (scriptClass.isInstance(script)) {
                return scriptClass.cast(script); 
            }
        }
        return null; 
    }
    
    /**
     * Returns a list of all scripts of the specified type attached to this GameObject.
     * <p>
     * This is a typed filter over {@link #getGameObjectScripts()}.
     *
     * @param <T>         the type of script to filter for
     * @param scriptClass the class object for the script type
     * @return a new ArrayList containing only matching scripts (never null)
     */
    public <T extends ScriptObject> ArrayList<T> GetComponents(Class<T> scriptClass) {
        ArrayList<T> result = new ArrayList<>();
        for (ScriptObject script : this.scripts) {
            if (scriptClass.isInstance(script)) {
                result.add(scriptClass.cast(script));
            }
        }
        return result;
    }

    /**
     * Sends a message (calls a named method) on all scripts attached to this GameObject.
     * <p>
     * If a script does not have the method, it is silently skipped.
     * The method is invoked with {@code setAccessible(true)} so private methods are callable.
     * </p>
     *
     * <p><b>Performance note:</b> This method uses reflection ({@link Method#invoke}) on every
     * call. It is suitable for editor messages or one-off events (e.g. on collision enter/exit,
     * triggered by {@link components.UIColliderComponent}). <b>Do not call this from hot loops</b>
     * such as {@link ScriptObject#Update(GameObject)} or {@link ScriptObject#FixedUpdate(GameObject)},
     * as the reflection overhead will degrade frame rate. For per-frame communication, cache the
     * component reference via {@link #GetComponent(Class)} or {@link #FindComponent(String, Class)}.
     * </p>
     *
     * @param methodName the name of the method to invoke
     * @param args       variable arguments to pass to the method
     */
    /**
     * Sends a message to all scripts attached to this GameObject.
     * <p>
     * For each script, attempts to invoke a method matching {@code methodName}
     * with the given arguments. If the direct parameter types don't match,
     * auto-unboxes wrapper types (Integer → int, Boolean → boolean, etc.)
     * and retries the lookup so that callers can pass primitive values like
     * {@code SendMessage("TakeDamage", 5)} and match {@code TakeDamage(int)}.
     * </p>
     *
     * @param methodName the name of the method to invoke
     * @param args       variable arguments to pass to the method
     */
    public void SendMessage(String methodName, Object... args) {
        Class<?>[] argTypes = new Class<?>[args.length];
        for (int i = 0; i < args.length; i++) {
            argTypes[i] = args[i] != null ? args[i].getClass() : Object.class;
        }

        for (ScriptObject script : this.scripts) {
            try {
                Method method = findMethodWithAutoUnbox(script.getClass(), methodName, argTypes);
                if (method != null) {
                    method.setAccessible(true);
                    method.invoke(script, args);
                }
            } catch (Exception e) {
                System.err.println("SendMessage error on " + script.getClass().getSimpleName()
                    + "." + methodName + ": " + e.getMessage());
            }
        }
    }

    /**
     * Attempts to find a method on the given class, trying the exact argument
     * types first, then auto-unwrapping any wrapper types to their primitive
     * equivalents (Integer → int, Boolean → boolean, Float → float, etc.).
     *
     * @param clazz    the class to search
     * @param name     the method name
     * @param argTypes the argument types (may contain wrapper types)
     * @return the matching Method, or null if none found
     */
    private static Method findMethodWithAutoUnbox(Class<?> clazz, String name, Class<?>[] argTypes) {
        try {
            return clazz.getMethod(name, argTypes);
        } catch (NoSuchMethodException e) {
            // Not found with exact types — try unboxing wrappers
        }

        // Build an alternative array with primitives where applicable
        Class<?>[] unboxed = new Class<?>[argTypes.length];
        for (int i = 0; i < argTypes.length; i++) {
            unboxed[i] = unbox(argTypes[i]);
        }
        try {
            return clazz.getMethod(name, unboxed);
        } catch (NoSuchMethodException e) {
            return null;
        }
    }

    /**
     * Maps a wrapper type to its corresponding primitive type.
     * Non-wrapper types are returned as-is.
     */
    private static Class<?> unbox(Class<?> type) {
        if (type == Integer.class) return int.class;
        if (type == Boolean.class) return boolean.class;
        if (type == Float.class) return float.class;
        if (type == Double.class) return double.class;
        if (type == Long.class) return long.class;
        if (type == Short.class) return short.class;
        if (type == Byte.class) return byte.class;
        if (type == Character.class) return char.class;
        return type;
    }

    // ==========================================
    // STATIC HELPER METHODS — Delegated to SceneQuery
    // ==========================================

    /**
     * Finds a GameObject by name in the active scene.
     * Delegates to {@link engine.scene.SceneQuery#find(engine.Scene, String)}.
     */
    public static GameObject Find(String name) {
        Scene scene = engine.EngineContext.getActiveScene();
        return scene != null ? engine.scene.SceneQuery.find(scene, name) : null;
    }

    /**
     * Finds a GameObject by name and returns a component of the specified type
     * attached to it.
     * Delegates to {@link engine.scene.SceneQuery#findComponent(engine.Scene, String, Class)}.
     */
    public static <T extends ScriptObject> T FindComponent(String objectName, Class<T> componentType) {
        Scene scene = engine.EngineContext.getActiveScene();
        return scene != null ? engine.scene.SceneQuery.findComponent(scene, objectName, componentType) : null;
    }

    /**
     * Reflection-based variant of {@link #FindComponent(String, Class)}.
     * Delegates to {@link engine.scene.SceneQuery#findComponent(engine.Scene, String, String)}.
     */
    public static ScriptObject findComponent(String objectName, String className) {
        Scene scene = engine.EngineContext.getActiveScene();
        return scene != null ? engine.scene.SceneQuery.findComponent(scene, objectName, className) : null;
    }
    
    /**
     * Returns whether this GameObject is active.
     * Inactive GameObjects are skipped during the update and render loops.
     */
    /** @return {@code true} if this object is carried into the next scene that loads */
    public boolean isKeepOnLoad() {
        return keepOnLoad;
    }

    /**
     * Marks this object to survive scene loads, or not. Only has an effect
     * on a top-level object.
     *
     * @param keep {@code true} to carry it into each scene that loads
     */
    public void setKeepOnLoad(boolean keep) {
        this.keepOnLoad = keep;
    }

    public boolean isActive() {
        return active;
    }

    /**
     * Returns whether this object and every parent above it are active.
     * Only such objects are updated, drawn, collided and lit.
     */
    public boolean isActiveInHierarchy() {
        for (GameObject o = this; o != null; o = o.parent) {
            if (!o.active) return false;
        }
        return true;
    }

    /**
     * Sets whether this GameObject is active.
     * Inactive objects are skipped during the game loop (update + render)
     * and are candidates for object pooling.
     */
    public void setActive(boolean active) {
        this.active = active;
    }

    public int getRenderLayer() {
        return renderLayer;
    }

    public void setRenderLayer(int layer) {
        if (this.renderLayer != layer) {
            this.renderLayer = layer;
            this.renderLayerDirty = true;
        }
    }
    
    /**
     * Returns true if the render layer has changed since the last sort.
     */
    public boolean isRenderLayerDirty() {
        return renderLayerDirty;
    }
    
    /**
     * Clears the dirty flag after sorting.
     */
    public void clearRenderLayerDirty() {
        this.renderLayerDirty = false;
    }
    
    
    
}