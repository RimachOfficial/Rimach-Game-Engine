package engine;
import java.util.ArrayList;
import com.google.gson.*;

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
        
        // Mark editor as needing a re-sort
        if (main.Main.editorPanel != null) {
            main.Main.editorPanel.markDirty();
        }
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
        
        // Mark editor as needing a re-sort
        if (main.Main.editorPanel != null) {
            main.Main.editorPanel.markDirty();
        }
    }
	
    public void Clear() {
        gameObjects.clear();
        invalidateFlatList();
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
		Gson gson = new GsonBuilder()
			    .registerTypeAdapter(ScriptObject.class, new ScriptObjectAdapter())
			    .registerTypeAdapter(java.awt.Color.class, new ScriptObjectAdapter.ColorAdapter())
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
	            .registerTypeAdapter(java.awt.Color.class, new ScriptObjectAdapter.ColorAdapter())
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
	            
	            // Resolve cross-references: ScriptObject-typed fields (e.g. UILabelComponent scoreLabel)
	            // that were serialized as nested data are now detached copies. This step replaces them
	            // with the real component instances from the scene.
	            loadedScene.resolveScriptCrossReferences();
	            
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
	
    /**
     * After deserialization, ScriptObject-typed fields (e.g. {@code UILabelComponent scoreLabel})
     * are serialized as nested JSON and deserialized as detached copies. This method scans all
     * GameObjects and their scripts, comparing the <b>field values</b> (by class type + field data)
     * against actual scene component instances. Matching copies are replaced with the real reference.
     */
    public void resolveScriptCrossReferences() {
        if (this.gameObjects == null) return;
        resolveScriptCrossReferencesRecursive(this.gameObjects);
    }
    
    private void resolveScriptCrossReferencesRecursive(java.util.ArrayList<GameObject> objects) {
        if (objects == null) return;
        for (GameObject obj : objects) {
            for (engine.ScriptObject script : obj.getGameObjectScripts()) {
                resolveFieldsForScript(script, obj);
            }
            resolveScriptCrossReferencesRecursive(obj.getChildren());
        }
    }
    
    /**
     * For a given script instance, scans its public fields looking for ScriptObject-typed fields
     * that contain detached copies. If a matching real component is found in the scene, the field
     * is updated to point to the real component.
     */
    private void resolveFieldsForScript(engine.ScriptObject script, GameObject owner) {
        java.lang.reflect.Field[] fields = script.getClass().getFields();
        for (java.lang.reflect.Field field : fields) {
            // Only handle ScriptObject-typed fields
            if (!engine.ScriptObject.class.isAssignableFrom(field.getType())) continue;
            
            // Skip the "scripts" list itself
            if (field.getType() == java.util.ArrayList.class) continue;
            
            try {
                engine.ScriptObject detachedValue = (engine.ScriptObject) field.get(script);
                if (detachedValue == null) continue;
                
                // The detached copy's class name tells us which component type to search for
                Class<?> targetType = detachedValue.getClass();
                
                // Search all GameObjects in the scene for a component of this type
                // whose field values match the detached copy
                engine.ScriptObject realComponent = findMatchingComponent(targetType, detachedValue, owner);
                
                if (realComponent != null) {
                    // Replace the detached copy with the real component reference
                    field.set(script, realComponent);
                }
            } catch (Exception e) {
                // Skip fields that can't be read
            }
        }
    }
    
    /**
     * Searches every GameObject in the scene for a component of the given type.
     * Compares the component's public field values to the detached copy. If field values
     * match, the component is the "real" one this reference should point to.
     * 
     * Skips the {@code owner} object to avoid matching the script against itself.
     */
    private engine.ScriptObject findMatchingComponent(Class<?> targetType, 
            engine.ScriptObject detachedCopy, GameObject owner) {
        return findMatchingComponentRecursive(this.gameObjects, targetType, detachedCopy, owner);
    }
    
    private engine.ScriptObject findMatchingComponentRecursive(java.util.ArrayList<GameObject> objects,
            Class<?> targetType, engine.ScriptObject detachedCopy, GameObject owner) {
        if (objects == null) return null;
        for (GameObject obj : objects) {
            if (obj == owner) {
                // Skip the owner - we're looking for OTHER objects' components
                engine.ScriptObject found = findMatchingComponentRecursive(
                    obj.getChildren(), targetType, detachedCopy, owner);
                if (found != null) return found;
                continue;
            }
            for (engine.ScriptObject script : obj.getGameObjectScripts()) {
                if (targetType.isInstance(script)) {
                    if (fieldsMatch(script, detachedCopy)) {
                        return script;
                    }
                }
            }
            engine.ScriptObject found = findMatchingComponentRecursive(
                obj.getChildren(), targetType, detachedCopy, owner);
            if (found != null) return found;
        }
        return null;
    }
    
    /**
     * Compares all public non-transient field values between a candidate real component
     * and the detached copy. If they differ in any field, it's not a match.
     */
    private boolean fieldsMatch(engine.ScriptObject candidate, engine.ScriptObject detached) {
        java.lang.reflect.Field[] fields = candidate.getClass().getFields();
        for (java.lang.reflect.Field field : fields) {
            int mod = field.getModifiers();
            if (java.lang.reflect.Modifier.isTransient(mod) || 
                java.lang.reflect.Modifier.isStatic(mod) ||
                java.lang.reflect.Modifier.isFinal(mod)) continue;
            
            // Skip ScriptObject-typed fields (those are the cross-refs we're resolving)
            if (engine.ScriptObject.class.isAssignableFrom(field.getType())) continue;
            
            try {
                Object val1 = field.get(candidate);
                Object val2 = field.get(detached);
                
                if (val1 == null && val2 == null) continue;
                if (val1 == null || val2 == null) return false;
                if (!val1.equals(val2)) return false;
            } catch (Exception e) {
                return false;
            }
        }
        return true;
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