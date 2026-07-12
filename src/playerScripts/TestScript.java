package playerScripts;

import engine.ScriptObject;

public class TestScript implements ScriptObject{
	String Dialog="Hello";
	
	public void Update() 
	{
		System.out.println(Dialog);
	}
}
