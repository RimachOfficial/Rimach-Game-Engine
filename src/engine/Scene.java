package engine;
import java.util.ArrayList;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.io.FileWriter;
import java.io.IOException;
public class Scene {

	private ArrayList<GameObject> gameObjects = new ArrayList<>();
	public void Add_GameObjects(GameObject obj) 
	{
		gameObjects.add(obj);
	    if (main.Main.objpl != null) {
	        main.Main.objpl.RefreshList();
	    }
	}
	
	public void remove_GameObject(GameObject removeObj) 
	{
		gameObjects.remove(removeObj);
        if (main.Main.objpl != null) {
            main.Main.objpl.RefreshList();
        }
	}
	
	public void Clear() {
        gameObjects.clear();
        if (main.Main.objpl != null) {
            main.Main.objpl.RefreshList();
        }
    }
	
	public  ArrayList<GameObject> GetGameObjects()
	{
		return this.gameObjects;
	}
	
	public void saveScene(String filePathwWithFileName) {
		Gson gson = new GsonBuilder()
			    .registerTypeAdapter(ScriptObject.class, new ScriptObjectAdapter())
			    .setPrettyPrinting()
			    .create();
        
        try (FileWriter writer = new FileWriter(filePathwWithFileName)) {
            // This ONE line converts the entire object tree into a JSON string
            gson.toJson(this, writer); 
            System.out.println("Scene saved via JSON!");
        } catch (IOException e) {
            e.printStackTrace();
        }
    }
	
	public static Scene loadScene(String filePathWithFileName) {
	    Gson gson = new GsonBuilder()
	            .registerTypeAdapter(ScriptObject.class, new ScriptObjectAdapter())
	            .setPrettyPrinting()
	            .create();

	    try (java.io.FileReader reader = new java.io.FileReader(filePathWithFileName)) {
	        
	        // This line reads the JSON, uses the Adapter to figure out which scripts to build, 
	        // and returns a fully populated Scene object.
	        Scene loadedScene = gson.fromJson(reader, Scene.class);
	        System.out.println("Scene loaded successfully from JSON!");
	        
	        return loadedScene;
	        
	    } catch (java.io.IOException e) {
	        System.err.println("Error: Could not load the scene file.");
	        e.printStackTrace();
	        return null; // Return null if it fails so the engine knows something went wrong
	    }
	}
	
}
