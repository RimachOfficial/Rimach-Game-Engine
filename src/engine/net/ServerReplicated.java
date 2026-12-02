package engine.net;

/**
 * Marks a script that the server copies from the scene's player template onto
 * each player that joins.
 * <p>
 * The player template is the scene object whose {@link NetworkIdentity} has
 * {@code isLocalPlayer = true}. Clients control that object directly. On a
 * dedicated server it is removed from the scene, and each joining player gets a
 * headless copy that carries only the template's {@code ServerReplicated}
 * scripts (with the template's field values), for example health, inventory
 * and colliders that server-side game logic needs to see.
 * </p>
 */
public interface ServerReplicated {
}
