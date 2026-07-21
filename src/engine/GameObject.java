package engine;

import java.util.ArrayList;

public class GameObject {
    private int x, y;
    private String Name;
    private int renderLayer = 0;
    private transient boolean renderLayerDirty = true; // Dirty flag for render sorting
    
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
     * Scripts are sorted by {@link ScriptObject#getExecutionOrder()} (stable sort).
     */
    public void UpdateEachScriptTheGameObjectHas() {
        // Sort scripts by execution order (stable sort preserves insertion order for equal priorities)
        java.util.List<ScriptObject> sortedScripts = new java.util.ArrayList<>(this.scripts);
        sortedScripts.sort(java.util.Comparator.comparingInt(ScriptObject::getExecutionOrder));

        // Phase 1: EarlyUpdate
        for (ScriptObject s : sortedScripts) {
            s.EarlyUpdate(this);
        }

        // Phase 2: Update
        for (ScriptObject s : sortedScripts) {
            s.Update(this);
        }

        // Phase 3: LateUpdate
        for (ScriptObject s : sortedScripts) {
            s.LateUpdate(this);
        }

        // Phase 4: FixedUpdate (currently runs once per frame; can be moved to fixed timestep later)
        for (ScriptObject s : sortedScripts) {
            s.FixedUpdate(this);
        }

        // Recurse into children
        for (GameObject child : this.children) {
            child.UpdateEachScriptTheGameObjectHas();
        }
    }

    /**
     * Renders all scripts sorted by {@link ScriptObject#getRenderOrder()}.
     * Lower values render first (behind).
     */
    public void RenderEachScriptTheGameObjectHas(java.awt.Graphics2D g2) {
        java.util.List<ScriptObject> sortedScripts = new java.util.ArrayList<>(this.scripts);
        sortedScripts.sort(java.util.Comparator.comparingInt(ScriptObject::getRenderOrder));

        for (ScriptObject s : sortedScripts) {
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
        x = posX;       
    }
    
    public void setGameObject_YPos(int posY) {
        y = posY;
    }
    
    /**
     * Searches the GameObject for a specific script class and returns it.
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