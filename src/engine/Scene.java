package engine;
import java.util.ArrayList;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;

import java.io.FileWriter;
import java.io.IOException;

public class Scene {

	private transient java.util.ArrayList<SceneListener> listeners = new java.util.ArrayList<>();
	
	private String name = "Untitled Scene";
	
	private transient GameObject selectedObject = null;
	
	private ArrayList<GameObject> gameObjects = new ArrayList<>();
	
	private transient String filePath = null;
	
	/** Tracks whether the scene has unsaved changes since last save. */
	private transient boolean isDirty = false;
	
	public String getFilePath() {
	    return this.filePath;
	}
	
	public void setFilePath(String filePath) {
	    this.filePath = filePath;
	}
	
	/**
	 * Returns true if the scene has unsaved changes.
	 */
	public boolean isDirty() {
	    return isDirty;
	}
	
	/**
	 * Marks the scene as having unsaved changes.
	 */
	public void markDirty() {
	    isDirty = true;
	}
	
	/**
	 * Clears the dirty flag (called after saving).
	 */
	public void clearDirty() {
	    isDirty = false;
	}
	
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
        
        if (parent != null) {
            parent.addChild(obj);
        } else {
            gameObjects.add(obj);
        }
        
        notifyListeners();
        
        // Mark editor as needing a re-sort
        if (main.Main.editorPanel != null) {
            main.Main.editorPanel.markDirty();
        }
    }
	
	public String getName() {
	    return this.name;
	}
	
    public void remove_GameObject(GameObject removeObj) {
        if (removeObj.getParent() != null) {
            removeObj.getParent().removeChild(removeObj);
        } else {
            gameObjects.remove(removeObj);
        }
        
        notifyListeners();
        
        // Mark editor as needing a re-sort
        if (main.Main.editorPanel != null) {
            main.Main.editorPanel.markDirty();
        }
    }
	
    public void Clear() {
        gameObjects.clear();
        notifyListeners();
        
        // Mark editor as needing a re-sort
        if (main.Main.editorPanel != null) {
            main.Main.editorPanel.markDirty();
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
            String cleanName = new java.io.File(filePathwWithFileName).getName();
            
            if (cleanName.contains(".")) {
                cleanName = cleanName.substring(0, cleanName.lastIndexOf("."));
            }
            
            this.name = cleanName;
            
            this.filePath = filePathwWithFileName;

            gson.toJson(this, writer); 
            System.out.println("Scene saved via JSON!");
            
            // Clear dirty flag after successful save
            isDirty = false;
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
	            String cleanName = new java.io.File(filePathWithFileName).getName();
	            if (cleanName.contains(".")) {
	                cleanName = cleanName.substring(0, cleanName.lastIndexOf("."));
	            }
	            loadedScene.name = cleanName;
	            
	            loadedScene.setFilePath(filePathWithFileName);
	            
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
	        
	        if (checkNameRecursive(obj.getChildren(), nameToCheck)) return true; 
	    }
	    return false;
	}
	
	public GameObject findGameObject(String nameToFind) {
	    return findGameObjectRecursive(this.gameObjects, nameToFind);
	}

	private GameObject findGameObjectRecursive(java.util.ArrayList<GameObject> list, String nameToFind) {
	    for (GameObject obj : list) {
	        if (obj.Get_GameObjectName().equals(nameToFind)) {
	            return obj;
	        }
	        
	        GameObject foundInChildren = findGameObjectRecursive(obj.getChildren(), nameToFind);
	        if (foundInChildren != null) {
	            return foundInChildren;
	        }
	    }
	    return null;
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
    
    /**
     * Removes all registered scene listeners.
     * Useful when replacing the active scene to prevent duplicate callbacks.
     */
    public void clearListeners() {
        if (listeners != null) {
            listeners.clear();
        }
    }

	public void notifyListeners() {
	    if (listeners != null) {
	        for (SceneListener l : listeners) {
	            l.onHierarchyChanged();
	        }
	    }
	    // Mark scene as having unsaved changes
	    isDirty = true;
	}
}