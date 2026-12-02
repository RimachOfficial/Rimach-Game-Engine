package demo;

import engine.EngineContext;

/** The frame time the demo scripts use: the engine's delta, or 1/60 s before it is set. */
final class DemoTime {

    private DemoTime() {}

    static float delta() {
        float dt = EngineContext.getDeltaSec();
        return dt > 0f ? dt : 1f / 60f;
    }
}
