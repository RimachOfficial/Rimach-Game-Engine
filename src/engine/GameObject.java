package engine;

import java.util.ArrayList;




public class GameObject {
	private int x,y;
	public String Name;
	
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
		for (ScriptObject s : scripts) {
            s.Update(); // This runs the script!
        }
	}
	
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
}
