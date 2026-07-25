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
    
    /** Whether this GameObject is active. Inactive objects are skipped during update/render/pooling. */
    private boolean active = true;
    
    /**
     * Tracks whether setGameObject_XPos/YPos was called externally since the last time
     * FollowParentTransform checked it. Used by FollowParentTransform to automatically
     * recalculate its offset when a script manually moves a child GameObject.
     */
    private transient boolean positionChanged = false;
    
    private transient GameObject parent = null; 
    private java.util.ArrayList<GameObject> children = new java.util.ArrayList<>();
    
    private ArrayList<ScriptObject> scripts = new ArrayList<>();
    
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
    }
    
    public void Remove_Script(ScriptObject script) {
        scripts.remove(script);
    }
    
    /**
     * Executes all script phases in order: EarlyUpdate -> Update -> LateUpdate -> FixedUpdate.
     * <p>
     * <b>Note:</b> Script sorting is no longer performed here. The engine's
     * {@link ParallelDispatcher} sorts scripts once per dispatch cycle and
     * calls the phases directly. This method exists for legacy/fallback use
     * and simply iterates the raw script list (insertion order).
     * </p>
     */
    /**
     * Runs all 4 lifecycle phases (EarlyUpdate → Update → FixedUpdate → LateUpdate)
     * on this object and its children, in the legacy interleaved manner.
     * <p>
     * <b>Deprecated:</b> Use the per-phase sweep methods instead, which are
     * called by the engine's {@code updateEachObject()} for proper global
     * phase ordering (all EarlyUpdates → all Updates → all FixedUpdates → all LateUpdates).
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
        for (ScriptObject s : this.scripts) {
            s.EarlyUpdate(this);
        }
        for (GameObject child : this.children) {
            child.runPhaseEarlyUpdate();
        }
    }

    /** Runs Update on this object and all descendants. */
    public void runPhaseUpdate() {
        for (ScriptObject s : this.scripts) {
            s.Update(this);
        }
        for (GameObject child : this.children) {
            child.runPhaseUpdate();
        }
    }

    /** Runs LateUpdate on this object and all descendants. */
    public void runPhaseLateUpdate() {
        for (ScriptObject s : this.scripts) {
            s.LateUpdate(this);
        }
        for (GameObject child : this.children) {
            child.runPhaseLateUpdate();
        }
    }

    /** Runs FixedUpdate on this object and all descendants. */
    public void runPhaseFixedUpdate() {
        for (ScriptObject s : this.scripts) {
            s.FixedUpdate(this);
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
    public void SendMessage(String methodName, Object... args) {
        Class<?>[] argTypes = new Class<?>[args.length];
        for (int i = 0; i < args.length; i++) {
            argTypes[i] = args[i] != null ? args[i].getClass() : Object.class;
        }

        for (ScriptObject script : this.scripts) {
            try {
                Method method = script.getClass().getMethod(methodName, argTypes);
                method.setAccessible(true);
                method.invoke(script, args);
            } catch (NoSuchMethodException e) {
                // Silently skip — script doesn't implement this message
            } catch (Exception e) {
                System.err.println("SendMessage error on " + script.getClass().getSimpleName()
                    + "." + methodName + ": " + e.getMessage());
            }
        }
    }

    // ==========================================
    // STATIC HELPER METHODS
    // ==========================================

    /**
     * Finds a GameObject by name in the active scene.
     * <p>
     * This is the equivalent of Unity's {@code GameObject.Find()} and searches
     * the entire hierarchy of {@code Main.activeScene}.
     *
     * @param name the exact name of the GameObject to find
     * @return the GameObject if found, or null if not found
     */
    public static GameObject Find(String name) {
        if (main.Main.activeScene == null) {
            main.ConsolePanel.writeLine("GameObject.Find: No active scene.");
            return null;
        }
        GameObject obj = main.Main.activeScene.findGameObject(name);
        if (obj == null) {
            main.ConsolePanel.writeLine("GameObject.Find: Object '" + name + "' not found in scene.");
        }
        return obj;
    }

    /**
     * Finds a GameObject by name and returns a component of the specified type
     * attached to it.
     * <p>
     * Example usage:
     * <pre>{@code
     * PlayerScript ps = GameObject.FindComponent("Player", PlayerScript.class);
     * if (ps != null) ps.TakeDamage(10);
     * }</pre>
     *
     * @param <T>           the type of component to retrieve
     * @param objectName    the name of the GameObject
     * @param componentType the class object for the component type
     * @return the component if found, or null if the object or component is missing
     */
    public static <T extends ScriptObject> T FindComponent(String objectName, Class<T> componentType) {
        GameObject obj = Find(objectName);
        if (obj == null) return null;
        T component = obj.GetComponent(componentType);
        if (component == null) {
            main.ConsolePanel.writeLine("GameObject.FindComponent: Component '" 
                + componentType.getSimpleName() + "' not found on '" + objectName + "'.");
        }
        return component;
    }

    /**
     * Reflection-based variant of {@link #FindComponent(String, Class)}.
     * <p>
     * Useful when the component class is not known at compile time
     * (e.g., when the class name comes from a configuration file).
     *
     * @param objectName      the name of the GameObject
     * @param className       the fully qualified class name of the component
     * @return the component cast to ScriptObject, or null if not found
     */
    public static ScriptObject findComponent(String objectName, String className) {
        try {
            Class<?> clazz = Class.forName(className);
            if (!ScriptObject.class.isAssignableFrom(clazz)) {
                main.ConsolePanel.writeLine("GameObject.findComponent: Class '" 
                    + className + "' does not implement ScriptObject.");
                return null;
            }
            @SuppressWarnings("unchecked")
            Class<? extends ScriptObject> scriptClass = (Class<? extends ScriptObject>) clazz;
            return FindComponent(objectName, scriptClass);
        } catch (ClassNotFoundException e) {
            main.ConsolePanel.writeLine("GameObject.findComponent: Class '" 
                + className + "' not found.");
            return null;
        }
    }
    
    /**
     * Returns whether this GameObject is active.
     * Inactive GameObjects are skipped during the update and render loops.
     */
    public boolean isActive() {
        return active;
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