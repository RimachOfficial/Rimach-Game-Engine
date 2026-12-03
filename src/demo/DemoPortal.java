package demo;

import components.AnimationComponent;
import components.LightComponent;
import components.ParticleEffectComponent;
import engine.GameObject;
import engine.ScriptObject;

/**
 * The exit. Closed until every gem is collected; once open it swirls, lights
 * up and sheds particles, and stepping into it wins the run. Its sprite and
 * {@link AnimationComponent} ("closed" and "open") draw it. Give it a trigger
 * collider, and optionally a {@link LightComponent} and a
 * {@link ParticleEffectComponent} (switched on when it opens), on the portal
 * or on a child placed at its centre.
 */
public class DemoPortal implements ScriptObject {

    /** Diameter in pixels (match the collider). */
    public int size = 56;

    private transient boolean open = false;
    private transient DemoGame game;
    private transient GameObject self;

    /** Called by {@link DemoGame} when a run starts. */
    void bind(DemoGame game, GameObject self) {
        this.game = game;
        this.self = self;
        applyEffects();
    }

    public boolean isOpen() { return open; }

    /** Opens the portal. */
    public void open() {
        if (open) return;
        open = true;
        applyEffects();
    }

    /** Closes the portal for a new run. */
    public void close() {
        open = false;
        applyEffects();
    }

    /** The player stepped into the portal. */
    public void enter(GameObject portalObj) {
        if (open && game != null) game.onPortalEntered();
    }

    private void applyEffects() {
        if (self == null) return;
        AnimationComponent animation = self.GetComponent(AnimationComponent.class);
        if (animation != null) animation.play(open ? "open" : "closed");
        ParticleEffectComponent fx = find(self, ParticleEffectComponent.class);
        if (fx != null) fx.emitOnUpdate = open;
        LightComponent light = find(self, LightComponent.class);
        if (light != null) {
            light.intensity = open ? 1.0f : 0.25f;
            light.radius = open ? 190f : 70f;
        }
    }

    /** The component on the portal itself, or on one of its children (e.g. a centred "core"). */
    private static <T extends ScriptObject> T find(GameObject obj, Class<T> type) {
        T own = obj.GetComponent(type);
        if (own != null) return own;
        for (GameObject child : obj.getChildren()) {
            T found = child.GetComponent(type);
            if (found != null) return found;
        }
        return null;
    }

    @Override
    public void Update(GameObject parent) {
        // Everything happens when the portal opens or closes.
    }
}
