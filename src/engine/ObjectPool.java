package engine;

import java.util.LinkedList;
import java.util.Queue;
import java.util.function.Supplier;

/**
 * A generic object pool that reuses GameObjects to reduce allocation overhead.
 * <p>
 * Usage:
 * <pre>{@code
 * ObjectPool<Bullet> bulletPool = new ObjectPool<>(Bullet::new, 10);
 * Bullet b = bulletPool.request();
 * // position and use the bullet...
 * bulletPool.returnObject(b);
 * }</pre>
 * </p>
 *
 * @param <T> the type of GameObject to pool (must have a no-arg constructor or be created via the supplier)
 */
public class ObjectPool<T extends GameObject> {

    private final Queue<T> pool = new LinkedList<>();
    private final Supplier<T> factory;
    @SuppressWarnings("unused")
    private final int initialCapacity;

    /**
     * Creates an ObjectPool with the given factory and pre-allocates
     * {@code initialCapacity} objects.
     *
     * @param factory          a Supplier that creates new T instances
     * @param initialCapacity  number of objects to pre-allocate
     */
    public ObjectPool(Supplier<T> factory, int initialCapacity) {
        this.factory = factory;
        this.initialCapacity = initialCapacity;
        preAllocate(initialCapacity);
    }

    /**
     * Creates an ObjectPool with the given factory and no pre-allocation.
     *
     * @param factory a Supplier that creates new T instances
     */
    public ObjectPool(Supplier<T> factory) {
        this(factory, 0);
    }

    private void preAllocate(int count) {
        for (int i = 0; i < count; i++) {
            T obj = factory.get();
            obj.setActive(false);
            pool.add(obj);
        }
    }

    /**
     * Requests an object from the pool. If the pool is empty, a new one
     * is created via the factory.
     *
     * @return an active, ready-to-use GameObject
     */
    public T request() {
        T obj = pool.poll();
        if (obj == null) {
            obj = factory.get();
        }
        obj.setActive(true);
        return obj;
    }

    /**
     * Returns an object to the pool. The object is deactivated and
     * made available for reuse.
     *
     * @param obj the object to return
     */
    public void returnObject(T obj) {
        if (obj == null) return;
        obj.setActive(false);
        pool.add(obj);
    }

    /**
     * Returns the number of currently available (inactive) objects in the pool.
     */
    public int availableCount() {
        return pool.size();
    }

    /**
     * Clears all objects from the pool. Existing objects are discarded.
     */
    public void clear() {
        pool.clear();
    }

    /**
     * Pre-allocates additional objects to the pool.
     *
     * @param count the number of new objects to create
     */
    public void preAllocateMore(int count) {
        preAllocate(count);
    }
}