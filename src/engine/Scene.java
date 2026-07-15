package engine;
import java.util.ArrayList;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.FileWriter;
import java.io.IOException;
public class Scene {

	private transient java.util.ArrayList<SceneListener> listeners = new java.util.ArrayList<>();
	
	private String name = "Untitled Scene";
	
	private GameObject selectedObject = null;
	
	private ArrayList<GameObject> gameObjects = new ArrayList<>();
	
	public void Add_GameObjects(GameObject obj) {
	    Add_GameObjects(obj, null);
	}
	
	public void Add_GameObjects(GameObject obj, GameObject parent) {
	    String baseName = obj.Get_GameObjectName();
	    String newName = baseName;
	    int index = 1;
	    
	    while (isNameTaken(newName)) {
	        newName = baseName + "[" + index + "]";
	        index++;
	    }
	    obj.Set_GameObjectName(newName);
	    
	    // If we have a parent, add it there. Otherwise, it's a root object!
	    if (parent != null) {
	        parent.addChild(obj);
	    } else {
	        gameObjects.add(obj);
	    }
	    
	    notifyListeners();
	}
	
	public String getName() {
	    return this.name;
	}
	
	public void remove_GameObject(GameObject removeObj) {
	    if (removeObj.getParent() != null) {
	        // Remove from the parent's branch
	        removeObj.getParent().removeChild(removeObj);
	    } else {
	        // Remove from the scene's root
	        gameObjects.remove(removeObj);
	    }
	    
	    notifyListeners();
	}
	
	public void Clear() {
        gameObjects.clear();
        notifyListeners();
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
            String cleanName = new java.io.File(filePathwWithFileName).getName();
            
            // 2. Strip the extension if there is one
            if (cleanName.contains(".")) {
                cleanName = cleanName.substring(0, cleanName.lastIndexOf("."));
            }
            
            this.name = cleanName;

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
	        
	        Scene loadedScene = gson.fromJson(reader, Scene.class);
	        System.out.println("Scene loaded successfully from JSON!");
	        
	        if (loadedScene != null) {
	            // Clean up the file name (from our earlier fix)
	            String cleanName = new java.io.File(filePathWithFileName).getName();
	            if (cleanName.contains(".")) {
	                cleanName = cleanName.substring(0, cleanName.lastIndexOf("."));
	            }
	            loadedScene.name = cleanName;
	            
	            loadedScene.restoreParents();
	        }
	        
	        return loadedScene;
	        
	    } catch (java.io.IOException e) {
	        System.err.println("Error: Could not load the scene file.");
	        e.printStackTrace();
	        return null;
	    }
	}
	
	public GameObject getSelectedObject() {
	    return this.selectedObject;
	}
	
	public void setSelectedObject(GameObject obj) {
	    this.selectedObject = obj;
	}
	
	public boolean isNameTaken(String nameToCheck) {
	    return checkNameRecursive(this.gameObjects, nameToCheck);
	}
	
	private boolean checkNameRecursive(java.util.ArrayList<GameObject> list, String nameToCheck) {
	    for (GameObject obj : list) {
	        if (obj.Get_GameObjectName().equals(nameToCheck)) return true;
	        
	        // Dig into the children!
	        if (checkNameRecursive(obj.getChildren(), nameToCheck)) return true; 
	    }
	    return false;
	}
	
	// Public entry point to find an object anywhere in the scene graph
	public GameObject findGameObject(String nameToFind) {
	    return findGameObjectRecursive(this.gameObjects, nameToFind);
	}

	// The recursive engine that digs down through children branches
	private GameObject findGameObjectRecursive(java.util.ArrayList<GameObject> list, String nameToFind) {
	    for (GameObject obj : list) {
	        // If this object matches, return it immediately
	        if (obj.Get_GameObjectName().equals(nameToFind)) {
	            return obj;
	        }
	        
	        // Otherwise, search this object's children recursively
	        GameObject foundInChildren = findGameObjectRecursive(obj.getChildren(), nameToFind);
	        if (foundInChildren != null) {
	            return foundInChildren; // Pass it back up if found deep down
	        }
	    }
	    return null; // Return null if it doesn't exist in this branch
	}
	
	public void restoreParents() {
	    if (this.gameObjects != null) {
	        for (GameObject rootObj : this.gameObjects) {
	            restoreParentsRecursive(rootObj);
	        }
	    }
	}

	private void restoreParentsRecursive(GameObject currentParent) {
	    if (currentParent.getChildren() != null) {
	        for (GameObject child : currentParent.getChildren()) {
	            
	            child.setParent(currentParent);
	            
	            
	            restoreParentsRecursive(child);
	        }
	    }
	}
	
	public void addListener(SceneListener listener) {
	    if (listeners == null) listeners = new java.util.ArrayList<>();
	    listeners.add(listener);
	}

	private void notifyListeners() {
	    if (listeners != null) {
	        for (SceneListener l : listeners) {
	            l.onHierarchyChanged();
	        }
	    }
	}
	
	
	
}
