package engine;

import java.util.ArrayList;

public class GameObject {
    private int x, y;
    private String Name;
    private int renderLayer = 0;
    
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
    
    public void UpdateEachScriptTheGameObjectHas() {
        for (ScriptObject s : this.scripts) {
            s.Update(this); 
        }
        
        for (GameObject child : this.children) {
            child.UpdateEachScriptTheGameObjectHas();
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
        this.renderLayer = layer;
    }
    
    
    
}