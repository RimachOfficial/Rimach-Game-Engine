package engine;

import java.util.ArrayList;

public class GameObject {
	int x,y;
	public String Name;
	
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
}
