package engine;

import java.util.ArrayList;

public class GameObject {
	private int x,y;
	private String Name;
	
	private transient GameObject parent = null; 
	private java.util.ArrayList<GameObject> children = new java.util.ArrayList<>();
	
	private ArrayList<ScriptObject> scripts = new ArrayList<>();
	
	public GameObject(int xPos,int yPos,String ObjectName) 
	{
		this.x=xPos;
		this.y=yPos;
		this.Name=ObjectName;
	}
	
	public void Add_Script(ScriptObject script) 
	{
		scripts.add(script);
	}
	
	public void UpdateEachScriptTheGameObjectHas() 
	{
	    for (ScriptObject s : this.scripts) {
	        s.Update(); 
	    }
	    
	    for (GameObject child : this.children) {
	        child.UpdateEachScriptTheGameObjectHas();
	    }
	}
	
	public String Get_GameObjectName() {return Name;}
	
	public void Set_GameObjectName(String newName) {
	    this.Name = newName;
	}
	
	public ArrayList<ScriptObject> getGameObjectScripts() {return this.scripts;}
	public GameObject getParent() { return parent; }
	public void setParent(GameObject parent) { this.parent = parent; }
	public java.util.ArrayList<GameObject> getChildren() { return children; }
	
	public void addChild(GameObject child) {
	    child.setParent(this);
	    this.children.add(child);
	}

	public void removeChild(GameObject child) {
	    child.setParent(null);
	    this.children.remove(child);
	}
	
	public int getGameObject_XPos()
	{
		return x;		
	}
	public int getGameObject_YPos()
	{
		return y;
	}
	
	public void setGameObject_XPos(int posX)
	{
		x = posX;		
	}
	public void setGameObject_YPos(int posY)
	{
		y = posY;
	}
	
	/**
	 * Searches the GameObject for a specific script class and returns it.
	 * Example usage: HealthScript hp = myObj.GetComponent(HealthScript.class);
	 */
	public <T extends ScriptObject> T GetComponent(Class<T> scriptClass) {
	    for (ScriptObject script : this.scripts) {
	        // isInstance checks if the script in our list matches the Class we are looking for
	        if (scriptClass.isInstance(script)) {
	            // Safely cast it to the correct type and return it
	            return scriptClass.cast(script); 
	        }
	    }
	    // If the object doesn't have this script attached, return null
	    return null; 
	}
}
