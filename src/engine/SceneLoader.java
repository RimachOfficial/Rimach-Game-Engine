package engine;

/**
 * Loads a scene while the game is playing: a level change, or reloading the
 * current level to start it over.
 * <p>
 * Scripts only ask for a load ({@link #requestLoad(String)} or
 * {@link #requestReload()}). The game loop carries it out between two frames,
 * after the frame that asked has finished, so no script ever sees the scene
 * swapped under it. The loaded scene is prepared like a scene that was just
 * played: the old scene's scripts are told play stopped, the local player is
 * spawned, the engine context points at the new scene and its scripts are told
 * play started. Then the host that draws the game is told to show it.
 * </p>
 */
public final class SceneLoader {

    /** The window that plays the game: the editor's game tab or the standalone player. */
    public interface Host {

        /**
         * The new scene is loaded and prepared. The host draws it from the next frame on.
         *
         * @param scene the scene now being played
         */
        void sceneLoaded(Scene scene);

        /**
         * The file a reload reads. By default the played scene's own file; the
         * editor plays a copy of the scene taken when Play was pressed.
         *
         * @param played the scene being played
         * @return the file to read, or {@code null} if the scene can't be reloaded
         */
        default String reloadSource(Scene played) {
            return played != null ? played.getFilePath() : null;
        }
    }

    private static final Object LOCK = new Object();
    /** The file a pending load reads; {@code null} with {@link #reloadPending} for a reload. */
    private static String pendingPath;
    private static boolean reloadPending;
    private static volatile Host host;

    private SceneLoader() {}

    /**
     * Sets the host told about loaded scenes, or {@code null} for none.
     *
     * @param host the window playing the game
     */
    public static void setHost(Host host) {
        SceneLoader.host = host;
    }

    /**
     * Asks for the scene file at {@code path} to replace the played scene after this frame.
     *
     * @param path the scene file to load
     */
    public static void requestLoad(String path) {
        if (path == null || path.isEmpty()) return;
        synchronized (LOCK) {
            pendingPath = path;
            reloadPending = false;
        }
    }

    /**
     * Asks for the played scene to be loaded again from its file after this
     * frame, which starts the level over.
     *
     * @return {@code false} if the played scene has no file to reload from
     */
    public static boolean requestReload() {
        String source = reloadSource(EngineContext.getActiveScene());
        if (source == null || source.isEmpty()) return false;
        synchronized (LOCK) {
            pendingPath = null;
            reloadPending = true;
        }
        return true;
    }

    /** @return {@code true} while a load is waiting for the end of the frame */
    public static boolean isLoadPending() {
        synchronized (LOCK) {
            return reloadPending || pendingPath != null;
        }
    }

    /** Drops a load that has not happened yet and forgets the host (play stopped). */
    public static void reset() {
        synchronized (LOCK) {
            pendingPath = null;
            reloadPending = false;
        }
        host = null;
    }

    /**
     * Carries out a pending load. Called by the game loop between frames,
     * while it holds the scene lock.
     *
     * @param played the scene played this frame
     * @param cs     the collision system the game runs with
     * @return the scene to play from now on: the loaded one, or {@code played}
     *         if nothing was asked for or the load failed
     */
    static Scene applyPending(Scene played, CollisionSystem cs) {
        String path;
        boolean reload;
        synchronized (LOCK) {
            path = pendingPath;
            reload = reloadPending;
            pendingPath = null;
            reloadPending = false;
        }
        if (path == null && !reload) return played;

        String source = reload ? reloadSource(played) : path;
        Scene loaded = source != null ? Scene.loadScene(source) : null;
        if (loaded == null) {
            EngineLog.info("[SceneLoader] Could not load " + source + "; the current scene keeps playing");
            return played;
        }
        loaded.setFilePath(reload && played != null && played.getFilePath() != null
            ? played.getFilePath() : source);

        java.util.List<GameObject> kept = takeKeptObjects(played);
        dropLoadedCopiesOf(kept, loaded);

        ScriptHooks.notifyPlayStopped(played);
        EngineContext.setGamePaused(false);
        LightSystem.setAmbientLevel(1f);   // each scene starts in daylight; its scripts set their own light
        PlayerSpawning.prepareLocalPlay(loaded);
        ScriptHooks.notifyPlayStarted(loaded);   // kept objects are not in it yet: they already play
        for (GameObject obj : kept) loaded.GetGameObjects().add(obj);
        if (!kept.isEmpty()) loaded.invalidateFlatListCache();
        EngineContext.initialize(cs, loaded);
        ScriptHooks.notifySceneLoaded(loaded);
        Host h = host;
        if (h != null) h.sceneLoaded(loaded);
        return loaded;
    }

    /**
     * Marks a top-level object to survive every scene load from now on, like
     * Unity's {@code DontDestroyOnLoad}. Its children come with it.
     *
     * @param obj the object to keep
     * @return {@code false} (and nothing is marked) if {@code obj} is null or
     *         is a child of another object
     */
    public static boolean keepOnLoad(GameObject obj) {
        if (obj == null) return false;
        if (obj.getParent() != null) {
            EngineLog.info("[SceneLoader] Only top-level objects can be kept on load; "
                + obj.Get_GameObjectName() + " is a child of " + obj.getParent().Get_GameObjectName());
            return false;
        }
        obj.setKeepOnLoad(true);
        return true;
    }

    /** Takes the kept top-level objects out of the scene being left, in scene order. */
    private static java.util.List<GameObject> takeKeptObjects(Scene played) {
        java.util.List<GameObject> kept = new java.util.ArrayList<>();
        if (played == null) return kept;
        for (GameObject obj : played.GetGameObjects()) {
            if (obj.isKeepOnLoad()) kept.add(obj);
        }
        if (!kept.isEmpty()) {
            played.GetGameObjects().removeAll(kept);
            played.invalidateFlatListCache();
        }
        return kept;
    }

    /**
     * Drops the loaded scene's own copies of kept objects: top-level objects
     * marked keep-on-load with the name of one that is carried over.
     */
    private static void dropLoadedCopiesOf(java.util.List<GameObject> kept, Scene loaded) {
        if (kept.isEmpty()) return;
        java.util.Set<String> names = new java.util.HashSet<>();
        for (GameObject obj : kept) names.add(obj.Get_GameObjectName());
        if (loaded.GetGameObjects().removeIf(o -> o.isKeepOnLoad() && names.contains(o.Get_GameObjectName()))) {
            loaded.invalidateFlatListCache();
        }
    }

    private static String reloadSource(Scene played) {
        Host h = host;
        return h != null ? h.reloadSource(played) : (played != null ? played.getFilePath() : null);
    }
}
