package engine;
import java.util.ArrayList;
import com.google.gson.*;

import java.io.FileWriter;
import java.io.IOException;

public class Scene {

    /**
     * Optional callback invoked after hierarchy mutations to signal the editor
     * that a re-sort/render is needed. Set by the editor (Main.java) at startup.
     * This replaces direct references to {@code main.Main.editorPanel} from the engine layer,
     * eliminating the editor coupling from engine code.
     */
    private transient Runnable editorRefreshCallback = null;

    /**
     * Sets the editor refresh callback.
     *
     * @param callback a Runnable that marks the editor panel as dirty and triggers repaint,
     *                 or null to disable
     */
    public void setEditorRefreshCallback(Runnable callback) {
        this.editorRefreshCallback = callback;
    }

    /**
     * Invokes the editor refresh callback if one is set.
     */
    private void notifyEditorRefresh() {
        if (editorRefreshCallback != null) {
            editorRefreshCallback.run();
        }
    }

	private transient java.util.ArrayList<SceneListener> listeners = new java.util.ArrayList<>();
	
	private String name = "Untitled Scene";
	
	private transient GameObject selectedObject = null;
	
	private ArrayList<GameObject> gameObjects = new ArrayList<>();
	
	private transient String filePath = null;
	
	/** Tracks whether the scene has unsaved changes since last save. */
	private transient boolean isDirty = false;
	
	// ==========================================
	// CACHED FLAT LIST (Fix 5: avoid repeated hierarchy traversals)
	// ==========================================

	/**
	 * Cached flat list of all GameObjects in the hierarchy.
	 * Rebuilt lazily when {@link #flatListDirty} is true.
	 * This avoids O(N × depth) recursion every frame for render/dispatch.
	 */
	private transient ArrayList<GameObject> flatListCache = null;

	/**
	 * Flag indicating the flat list cache is stale and must be rebuilt
	 * on the next call to {@link #getCachedFlatList()}.
	 */
	private transient boolean flatListDirty = true;

	/**
	 * Invalidates the flat list cache.
	 * Must be called whenever the hierarchy changes:
	 * {@link #Add_GameObjects(GameObject)}, {@link #Add_GameObjects(GameObject, GameObject)},
	 * {@link #remove_GameObject(GameObject)}, {@link #Clear()},
	 * or when a parent/child relationship is modified directly.
	 */
	private void invalidateFlatList() {
		flatListDirty = true;
	}

	/**
	 * Returns a flat list of all GameObjects in the scene hierarchy,
	 * using a cached copy that is rebuilt only when the hierarchy changes.
	 * <p>
	 * This replaces repeated calls to {@link #getAllGameObjectsFlat()}
	 * which traverses the entire tree each time.
	 * </p>
	 *
	 * @return a flat list of all GameObjects (root + children, recursively)
	 */
	public ArrayList<GameObject> getCachedFlatList() {
		if (flatListDirty || flatListCache == null) {
			flatListCache = getAllGameObjectsFlat();
			flatListDirty = false;
		}
		return flatListCache;
	}
	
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
            // Auto-attach FollowParentTransform with the correct offset
            attachFollowParentTransform(obj);
        } else {
            gameObjects.add(obj);
        }
        
        invalidateFlatList();
        notifyListeners();
        notifyEditorRefresh();
    }
    
    /**
     * Attaches a {@code FollowParentTransform} component to the given GameObject
     * with the offset calculated from its current world position relative to its parent.
     */
    public static void attachFollowParentTransform(GameObject obj) {
        GameObject par = obj.getParent();
        if (par == null) return;
        
        // Check if already has one
        if (obj.GetComponent(components.FollowParentTransform.class) != null) return;
        
        components.FollowParentTransform follow = new components.FollowParentTransform();
        follow.offsetX = obj.getGameObject_XPos() - par.getGameObject_XPos();
        follow.offsetY = obj.getGameObject_YPos() - par.getGameObject_YPos();
        obj.Add_Script(follow);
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
        
        invalidateFlatList();
        notifyListeners();
        notifyEditorRefresh();
    }
	
    public void Clear() {
        gameObjects.clear();
        invalidateFlatList();
        notifyListeners();
        notifyEditorRefresh();
    }
	
	public  ArrayList<GameObject> GetGameObjects()
	{
		return this.gameObjects;
	}
	
	/**
	 * Returns a flat list of ALL GameObjects in the scene hierarchy,
	 * including both root objects and their nested children (recursively).
	 * Use this for collision queries so nested child objects are not invisible.
	 * <p>
	 * <b>Performance note:</b> This method traverses the full hierarchy each
	 * call. For repeated access per frame, use {@link #getCachedFlatList()}
	 * which returns a precomputed copy that is rebuilt only when the hierarchy changes.
	 * </p>
	 */
	public ArrayList<GameObject> getAllGameObjectsFlat() {
	    ArrayList<GameObject> flat = new ArrayList<>();
	    flattenRecursive(this.gameObjects, flat);
	    return flat;
	}

	private void flattenRecursive(ArrayList<GameObject> source, ArrayList<GameObject> out) {
	    for (GameObject obj : source) {
	        out.add(obj);
	        flattenRecursive(obj.getChildren(), out);
	    }
	}
	
	public void saveScene(String filePathwWithFileName) {
		Gson gson = engine.ScriptObjectAdapter.createGson(true);
        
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
	    Gson gson = engine.ScriptObjectAdapter.createGson(true);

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
	            
            // Resolve cross-references: ScriptObject-typed fields (e.g. UILabelComponent scoreLabel)
            // that were serialized as nested data are now detached copies. This step replaces them
            // with the real component instances from the scene.
            engine.scene.CrossReferenceResolver.resolve(loadedScene);
	            
	            // Invalidate flat list on fresh load so it gets rebuilt on first access
	            loadedScene.invalidateFlatList();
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
	            
	            // Attach FollowParentTransform to children that don't already have it
	            // (for backwards compatibility with scenes saved before this feature existed)
	            attachFollowParentTransform(child);
	            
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