package testScripts;

import engine.*;
import engine.collision.ColliderEntry;
import engine.collision.SpatialGrid;
import engine.math.BoundingBox;
import engine.pathfinding.AStarSolver;
import engine.Pathfinding.WalkableCallback;
import engine.particles.ParticleConfig;
import engine.particles.ParticleRenderer;
import engine.particles.ParticleSnapshot;

import components.SpriteComponent;
import components.UIColliderComponent;
import components.LightComponent;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.MultipleGradientPaint.CycleMethod;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Microbenchmark suite that measures the latency of each engine subsystem.
 * Each test runs the target operation many times and reports ns/call and calls/sec.
 */
public class PerformanceBenchmark {

    private final List<String> results = new ArrayList<>();
    private static final int WARMUP = 10_000;
    private static final int ITERATIONS = 50_000;
    private static final int HIGH_ITER = 5_000;
    private int passed = 0;
    private int failed = 0;

    public void run() {
        results.add("========================================");
        results.add("  Performance Microbenchmark Suite");
        results.add("  Warmup: " + WARMUP + " | Measure: " + ITERATIONS + " iterations");
        results.add("========================================");
        results.add("");

        // Core basics
        safeRun("GetComponent", this::benchGetComponent);
        safeRun("AddScript", this::benchAddScript);
        safeRun("ScriptIteration", this::benchScriptIteration);
        safeRun("ScriptSorting (render hot path)", this::benchScriptSorting);
        safeRun("SpatialGrid bin", this::benchSpatialGridBin);
        safeRun("SpatialGrid query", this::benchSpatialGridQuery);
        safeRun("BoundingBox overlap", this::benchBoundingBoxOverlap);
        safeRun("Collision register", this::benchCollisionRegister);
        safeRun("MovementResolver alloc", this::benchMovementResolve);
        safeRun("drawImage", this::benchDrawImage);
        safeRun("SpriteBatcher draw", this::benchSpriteBatcher);
        safeRun("SpriteBatcher flush", this::benchSpriteBatcherFlush);
        safeRun("Particle emit", this::benchParticleEmit);
        safeRun("Particle simulate", this::benchParticleSimulate);
        safeRun("Particle render", this::benchParticleRender);
        safeRun("LightSystem register", this::benchLightRegistration);
        safeRun("Camera update", this::benchCameraUpdate);
        safeRun("Camera Math.pow vs exp", this::benchCameraMathPow);
        safeRun("A* small grid", this::benchAStarSmallGrid);
        safeRun("A* large grid", this::benchAStarLargeGrid);
        safeRun("MathUtils.lerp", this::benchMathUtilsLerp);
        safeRun("Math.pow vs exp", this::benchMathUtilsPowVsExp);
        safeRun("Audio volume math", this::benchAudioVolumeMath);
        safeRun("TimerManager", this::benchTimerManager);

        // SceneRenderer pipeline
        safeRun("SceneRender full pipeline 50 objs", this::benchSceneRenderFull);
        safeRun("SceneRender flat list sort 200 objs", this::benchSceneRenderFlatSort);
        safeRun("SceneRender script iter + render", this::benchSceneRenderScriptIter);
        safeRun("SceneRender camera transform", this::benchSceneRenderCameraXform);

        // Shadow / Light geometry
        safeRun("Light shadow 4 AABB edges", this::benchShadowPoly4Edges);
        safeRun("Light shadow 20 colliders", this::benchShadowPoly20Colliders);
        safeRun("Area subtraction 1 polygon", this::benchAreaSubtract1);
        safeRun("Area subtraction 10 polygons", this::benchAreaSubtract10);
        safeRun("RadialGradientPaint create", this::benchRadialGradientPaint);
        safeRun("Light shadow tilemap 20x20", this::benchShadowPolyTilemap);
        safeRun("Light full renderWithGeometry", this::benchFullRenderLightWithGeo);
        safeRun("Light getEntriesInRadius 20", this::benchGetEntriesInRadius);

        // Particle heavy
        safeRun("Particle emit 1000 burst", this::benchParticleEmit1000);
        safeRun("Particle simulate 2000", this::benchParticleSimulate2000);
        safeRun("Particle render 2000 CIRCLE", this::benchParticleRender2000);
        safeRun("Particle render 2000 SQUARE", this::benchParticleRender2000Square);
        safeRun("Particle render 2000 DIAMOND", this::benchParticleRender2000Diamond);
        safeRun("Particle render 5000 CIRCLE", this::benchParticleRender5000);
        safeRun("Particle SoA compact 1000->500", this::benchParticleCompact);
        safeRun("Particle spawn drain 1000", this::benchParticleSpawnDrain);

        // Camera heavy
        safeRun("Camera worldToScreen 50k", this::benchCameraWorldToScreen);
        safeRun("Camera screenToWorld 50k", this::benchCameraScreenToWorld);
        safeRun("Camera getViewBounds", this::benchCameraViewBounds);
        safeRun("Camera follow + clamp", this::benchCameraFollowClamp);

        // Collision heavy
        safeRun("Collision moveAndCollide slide", this::benchCollisionMoveSlide);
        safeRun("Collision getOverlapping 50", this::benchCollisionOverlap50);
        safeRun("Collision queryBox 50", this::benchCollisionQueryBox50);
        safeRun("SpatialGrid 200 entries", this::benchSpatialGrid200Entries);

        // GameObject heavy
        safeRun("GameObject flatten hierarchy 100", this::benchGameObjectFlatten100);
        safeRun("GameObject Find by name 200", this::benchGameObjectFind200);
        safeRun("GameObject SendMessage reflec", this::benchSendMessage);

        // Math heavy
        safeRun("MathUtils.distance 50k", this::benchMathDistance);
        safeRun("MathUtils.clamp 50k", this::benchMathClamp);

        // New: missing subsystems
        safeRun("ScreenShake full lifecycle", this::benchScreenShake);
        safeRun("Easing easeOutBounce", this::benchEasingBounce);
        safeRun("ObjectPool request+return", this::benchObjectPool);
        safeRun("SceneSerializer JSON roundtrip", this::benchSceneSerializer);
        safeRun("InputManager isKeyDown poll", this::benchInputManager);
        safeRun("AnimationComponent frame advance", this::benchAnimationComponent);

        // Networking benchmarks
        safeRun("NetId HashMap O(1) lookup 200 entities", this::benchNetIdHashMap);
        safeRun("NetId linear O(N) scan 200 entities", this::benchNetIdLinearScan);

        results.add("");
        results.add("========================================");
        results.add("  Benchmark Complete");
        results.add("  Passed: " + passed + "/" + (passed + failed));
        results.add("========================================");
    }

    private void safeRun(String name, Runnable benchmark) {
        try { benchmark.run(); passed++; }
        catch (Exception e) {
            results.add("  FAIL: " + name + " -- " + e.getClass().getSimpleName() + ": " + e.getMessage());
            failed++;
        }
    }

    public List<String> getResults() { return results; }

    // ==========================================
    //  CORE BENCHMARKS (1-24)
    // ==========================================

    private void benchGetComponent() {
        GameObject obj = new GameObject(0,0,"B"); obj.Add_Script(new SpriteComponent());
        for (int i = 0; i < WARMUP; i++) obj.GetComponent(SpriteComponent.class);
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) obj.GetComponent(SpriteComponent.class); long e=System.nanoTime();
        report("GetComponent (hit, linear scan)",ITERATIONS,s,e); passed++;
    }

    private void benchAddScript() {
        GameObject obj = new GameObject(0,0,"B");
        // Suppress stdout during this benchmark so the 49,999 "already attached"
        // warnings don't spam the build output and skew the timing measurement.
        java.io.PrintStream out = System.out;
        System.setOut(new java.io.PrintStream(new java.io.OutputStream() {
            public void write(int b) {} public void write(byte[] b, int o, int l) {}
        }));
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) obj.Add_Script(new SpriteComponent()); long e=System.nanoTime();
        System.setOut(out);
        report("AddScript",ITERATIONS,s,e); passed++;
    }

    private void benchScriptIteration() {
        GameObject obj = new GameObject(0,0,"B");
        obj.Add_Script(new SpriteComponent()); obj.Add_Script(new UIColliderComponent()); obj.Add_Script(new LightComponent());
        for (int i = 0; i < WARMUP; i++) for (ScriptObject sc : obj.getGameObjectScripts()) { if (sc.getExecutionOrder() > -100) {} }
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) for (ScriptObject sc : obj.getGameObjectScripts()) { if (sc.getExecutionOrder() > -100) {} } long e=System.nanoTime();
        report("Script iteration (3 scripts)",ITERATIONS,s,e); passed++;
    }

    private void benchScriptSorting() {
        ArrayList<GameObject> objs = new ArrayList<>();
        for (int i = 0; i < 5; i++) { GameObject o = new GameObject(0,0,"O"+i); o.Add_Script(new SpriteComponent()); o.Add_Script(new UIColliderComponent()); o.Add_Script(new LightComponent()); o.Add_Script(new ParticleEffectBench()); objs.add(o); }
        for (int i = 0; i < WARMUP; i++) for (GameObject o : objs) { ArrayList<ScriptObject> sorted = new ArrayList<>(o.getGameObjectScripts()); sorted.sort(Comparator.comparingInt(ScriptObject::getRenderOrder)); }
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) for (GameObject o : objs) { ArrayList<ScriptObject> sorted = new ArrayList<>(o.getGameObjectScripts()); sorted.sort(Comparator.comparingInt(ScriptObject::getRenderOrder)); } long e=System.nanoTime();
        report("Script sort + alloc (SceneRenderer hot path)",ITERATIONS,s,e); passed++;
    }

    private void benchSpatialGridBin() {
        SpatialGrid g = new SpatialGrid(64); GameObject o = new GameObject(100,100,"G"); ColliderEntry en = new ColliderEntry(o,new BoundingBox(100,100,50,50),false);
        for (int i = 0; i < WARMUP; i++) { g.clear(); g.bin(en); }
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) { g.clear(); g.bin(en); } long e=System.nanoTime();
        report("SpatialGrid bin()",ITERATIONS,s,e); passed++;
    }

    private void benchSpatialGridQuery() {
        SpatialGrid g = new SpatialGrid(64);
        for (int i = 0; i < 20; i++) { GameObject o = new GameObject(i*30,i*30,"Q"+i); g.bin(new ColliderEntry(o,new BoundingBox(i*30,i*30,50,50),false)); }
        BoundingBox q = new BoundingBox(0,0,200,200);
        for (int i = 0; i < WARMUP; i++) g.getEntriesInRange(q);
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) g.getEntriesInRange(q); long e=System.nanoTime();
        report("SpatialGrid query (20 entries)",ITERATIONS,s,e); passed++;
    }

    private void benchBoundingBoxOverlap() {
        BoundingBox a = new BoundingBox(100,100,50,50), b = new BoundingBox(120,120,50,50);
        for (int i = 0; i < WARMUP; i++) a.overlaps(b);
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) a.overlaps(b); long e=System.nanoTime();
        report("BoundingBox.overlaps()",ITERATIONS,s,e); passed++;
    }

    private void benchCollisionRegister() {
        CollisionSystem cs = new CollisionSystem(); GameObject o = new GameObject(50,50,"R"); BoundingBox bx = new BoundingBox(50,50,30,30);
        for (int i = 0; i < WARMUP; i++) { cs.clear(); cs.registerCollider(o,bx); }
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) { cs.clear(); cs.registerCollider(o,bx); } long e=System.nanoTime();
        report("CollisionSystem registerCollider()",ITERATIONS,s,e); passed++;
    }

    private void benchMovementResolve() {
        ArrayList<List<ColliderEntry>> ll = new ArrayList<>();
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) { List<ColliderEntry> c = new ArrayList<>(); ll.add(c); } long e=System.nanoTime();
        @SuppressWarnings("unused") int trash = ll.size();
        report("new ArrayList<>() allocation (movement hot path)",ITERATIONS,s,e); passed++;
    }

    private void benchDrawImage() {
        BufferedImage img = new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB); BufferedImage tgt = new BufferedImage(800,600,BufferedImage.TYPE_INT_ARGB); Graphics2D g2 = tgt.createGraphics();
        for (int i = 0; i < WARMUP; i++) g2.drawImage(img,0,0,null);
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) g2.drawImage(img,0,0,null); long e=System.nanoTime(); g2.dispose();
        report("drawImage(32x32)",ITERATIONS,s,e); passed++;
    }

    private void benchSpriteBatcher() {
        SpriteBatcher b = SpriteBatcher.getInstance(); BufferedImage img = new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        for (int i = 0; i < WARMUP; i++) { b.begin(); b.draw(img,0,0,32,32,0,0,32,32); b.end(); }
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) { b.begin(); b.draw(img,0,0,32,32,0,0,32,32); b.end(); } long e=System.nanoTime();
        report("SpriteBatcher.draw (single quad)",ITERATIONS,s,e); passed++;
    }

    private void benchSpriteBatcherFlush() {
        SpriteBatcher b = SpriteBatcher.getInstance(); BufferedImage img = new BufferedImage(32,32,BufferedImage.TYPE_INT_ARGB);
        BufferedImage tgt = new BufferedImage(800,600,BufferedImage.TYPE_INT_ARGB); Graphics2D g2 = tgt.createGraphics();
        for (int w = 0; w < 100; w++) { b.begin(); for (int j=0;j<200;j++) b.draw(img,(j%20)*40,(j/20)*40,32,32,0,0,32,32); g2.setBackground(new Color(0,0,0,0)); g2.clearRect(0,0,800,600); b.flush(g2); }
        long s=System.nanoTime(); for(int i=0;i<1000;i++) { b.begin(); for(int j=0;j<200;j++) b.draw(img,(j%20)*40,(j/20)*40,32,32,0,0,32,32); g2.setBackground(new Color(0,0,0,0)); g2.clearRect(0,0,800,600); b.flush(g2); } long e=System.nanoTime(); g2.dispose();
        report("SpriteBatcher flush (200 quads)",1000,s,e); passed++;
    }

    private void benchParticleEmit() {
        ParticleConfig cfg = new ParticleConfig(); cfg.lifetimeMin=1; cfg.lifetimeMax=2; cfg.speedMin=50; cfg.speedMax=100;
        ParticleEmitter.clear(); for(int i=0;i<100;i++) { ParticleEmitter.emitBurst(cfg,100,0,0); ParticleEmitter.clear(); }
        long s=System.nanoTime(); for(int i=0;i<HIGH_ITER;i++) { ParticleEmitter.emitBurst(cfg,10,0,0); ParticleEmitter.clear(); } long e=System.nanoTime();
        report("Particle emitBurst (10 particles)",HIGH_ITER,s,e); passed++;
    }

    private void benchParticleSimulate() {
        ParticleConfig cfg = new ParticleConfig(); cfg.lifetimeMin=5; cfg.lifetimeMax=5; cfg.speedMin=10; cfg.speedMax=10;
        ParticleEmitter.clear(); ParticleEmitter.emitBurst(cfg,500,0,0);
        for(int i=0;i<100;i++) ParticleEmitter.update(1f/60f);
        long s=System.nanoTime(); for(int i=0;i<HIGH_ITER;i++) ParticleEmitter.update(1f/60f); long e=System.nanoTime(); ParticleEmitter.clear();
        report("Particle update (500 particles, 1 tick)",HIGH_ITER,s,e); passed++;
    }

    private void benchParticleRender() {
        int N=500; Random r=new Random(42); float[] xs=new float[N],ys=new float[N],sizes=new float[N],alphas=new float[N]; int[] colors=new int[N],shapes=new int[N];
        for(int i=0;i<N;i++){xs[i]=r.nextFloat()*800;ys[i]=r.nextFloat()*600;sizes[i]=r.nextFloat()*8+2;colors[i]=0xFFFFFFFF;alphas[i]=1;shapes[i]=0;}
        ParticleSnapshot snap=new ParticleSnapshot(xs,ys,sizes,colors,alphas,shapes,N);
        BufferedImage tgt=new BufferedImage(800,600,BufferedImage.TYPE_INT_ARGB); Graphics2D g2=tgt.createGraphics();
        for(int i=0;i<100;i++) ParticleRenderer.renderBuffer(g2,snap,0,0,1,0,0,800,600);
        long s=System.nanoTime(); for(int i=0;i<500;i++) ParticleRenderer.renderBuffer(g2,snap,0,0,1,0,0,800,600); long e=System.nanoTime(); g2.dispose();
        report("ParticleRenderer (500 particles, 800x600)",500,s,e); passed++;
    }

    private void benchLightRegistration() {
        LightComponent l=new LightComponent(); l.radius=200; l.intensity=1; GameObject p=new GameObject(400,300,"L");
        for(int i=0;i<WARMUP;i++){LightSystem.clearLights();LightSystem.registerLight(l,p);}
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++){LightSystem.clearLights();LightSystem.registerLight(l,p);} long e=System.nanoTime(); LightSystem.clearLights();
        report("LightSystem registerLight()",ITERATIONS,s,e); passed++;
    }

    private void benchCameraUpdate() {
        Camera cam=new Camera(800,600); GameObject t=new GameObject(200,200,"T"); cam.setFollowTarget(t); EngineContext.setDeltaSec(1f/60f);
        for(int i=0;i<WARMUP;i++) cam.update();
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) cam.update(); long e=System.nanoTime();
        report("Camera.update() (with Math.pow)",ITERATIONS,s,e); passed++;
    }

    private void benchCameraMathPow() {
        float ss=0.1f,dt=1f/60f; float acc=0;
        for(int i=0;i<WARMUP;i++) acc+=(float)Math.pow(1f-ss,dt*60f);
        long s1=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) acc+=(float)Math.pow(1f-ss,dt*60f); long e1=System.nanoTime();
        double lf=Math.log(1.0-ss);
        long s2=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) acc+=(float)Math.exp(lf*dt*60f); long e2=System.nanoTime();
        long s3=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) acc+=ss*dt*60f; long e3=System.nanoTime();
        if(acc>-1){} report("Camera: Math.pow() lerp",ITERATIONS,s1,e1); report("Camera: Math.exp() lerp",ITERATIONS,s2,e2); report("Camera: Taylor approx lerp",ITERATIONS,s3,e3); passed++;
    }

    private void benchAStarSmallGrid() {
        WalkableCallback w=(x,y)->true;
        for(int i=0;i<100;i++) AStarSolver.search(0,0,19,19,w,20,20);
        long s=System.nanoTime(); for(int i=0;i<500;i++) AStarSolver.search(0,0,19,19,w,20,20); long e=System.nanoTime();
        report("A* search (20x20 empty grid)",500,s,e); passed++;
    }

    private void benchAStarLargeGrid() {
        WalkableCallback w=(x,y)->true;
        for(int i=0;i<10;i++) AStarSolver.search(0,0,99,99,w,100,100);
        long s=System.nanoTime(); for(int i=0;i<50;i++) AStarSolver.search(0,0,99,99,w,100,100); long e=System.nanoTime();
        report("A* search (100x100 empty grid)",50,s,e); passed++;
    }

    private void benchMathUtilsLerp() {
        float acc=0; for(int i=0;i<WARMUP;i++) acc+=MathUtils.lerp(0,100,0.5f);
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) acc+=MathUtils.lerp(0,100,0.5f); long e=System.nanoTime();
        long s2=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) acc+=0+(100-0)*0.5f; long e2=System.nanoTime();
        if(acc>-1){} report("MathUtils.lerp()",ITERATIONS,s,e); report("Inline lerp (reference)",ITERATIONS,s2,e2); passed++;
    }

    private void benchMathUtilsPowVsExp() {
        float acc=0; for(int i=0;i<WARMUP;i++) acc+=(float)Math.pow(0.9f,0.5f);
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) acc+=(float)Math.pow(0.9f,0.5f); long e=System.nanoTime();
        double lb=Math.log(0.9);
        long s2=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) acc+=(float)Math.exp(lb*0.5f); long e2=System.nanoTime();
        if(acc>-1){} report("Math.pow(float, float)",ITERATIONS,s,e); report("Math.exp(Math.log(base)*exp)",ITERATIONS,s2,e2); passed++;
    }

    private void benchAudioVolumeMath() {
        float acc=0; for(int i=0;i<WARMUP;i++) acc+=20f*(float)Math.log10(0.5f);
        long s=System.nanoTime(); for(int i=0;i<ITERATIONS;i++) acc+=20f*(float)Math.log10(0.5f); long e=System.nanoTime();
        if(acc>-1){} report("Audio linearToDecibel (Math.log10)",ITERATIONS,s,e); passed++;
    }

    private void benchTimerManager() {
        for(int i=0;i<100;i++) TimerManager.delay(1f,()->{}); TimerManager.cancelAll();
        long s=System.nanoTime(); for(int i=0;i<HIGH_ITER;i++) { TimerManager.delay(1f,()->{}); TimerManager.update(0.016f); } long e=System.nanoTime(); TimerManager.cancelAll();
        report("TimerManager add + tick",HIGH_ITER,s,e); passed++;
    }

    // ==========================================
    //  SCENE RENDERER
    // ==========================================

    private void benchSceneRenderFull() {
        // Simulate rendering 50 objects with 3 scripts each (editor view, no camera)
        Scene scene = new Scene(); scene.setName("Bench");
        for (int i = 0; i < 50; i++) {
            GameObject obj = new GameObject(i*10, i*10, "Obj"+i);
            obj.Add_Script(new SpriteComponent());
            obj.Add_Script(new UIColliderComponent());
            obj.Add_Script(new DummyScript());
            scene.Add_GameObjects(obj);
        }
        BufferedImage tgt = new BufferedImage(800, 600, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = tgt.createGraphics();
        ArrayList<GameObject> flatList = new ArrayList<>();
        Camera cam = new Camera(800, 600); Camera.setCurrent(cam);
        for (int i = 0; i < 100; i++) SceneRenderer.renderScene(g2, cam, scene, flatList, false, 800, 600);
        long s = System.nanoTime(); for (int i = 0; i < 500; i++) SceneRenderer.renderScene(g2, cam, scene, flatList, false, 800, 600); long e = System.nanoTime();
        g2.dispose(); report("SceneRenderer.renderScene (50 objs, editor)", 500, s, e); passed++;
    }

    private void benchSceneRenderFlatSort() {
        Scene scene = new Scene(); scene.setName("Bench");
        for (int i = 0; i < 200; i++) { GameObject obj = new GameObject(i*5,i*5,"O"+i); scene.Add_GameObjects(obj); }
        ArrayList<GameObject> flatList = new ArrayList<>();
        for (int i = 0; i < 100; i++) { flatList.clear(); flatList.addAll(scene.getCachedFlatList()); flatList.sort(Comparator.comparingInt(GameObject::getRenderLayer)); }
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) { flatList.clear(); flatList.addAll(scene.getCachedFlatList()); flatList.sort(Comparator.comparingInt(GameObject::getRenderLayer)); } long e = System.nanoTime();
        report("SceneRenderer flat list sort (200 objs)", ITERATIONS, s, e); passed++;
    }

    private void benchSceneRenderScriptIter() {
        // Simulate iterating scripts on 100 objects
        ArrayList<GameObject> objs = new ArrayList<>();
        for (int i = 0; i < 100; i++) {
            GameObject o = new GameObject(0,0,"O"+i);
            o.Add_Script(new SpriteComponent()); o.Add_Script(new UIColliderComponent());
            objs.add(o);
        }
        Graphics2D fakeG2 = new BufferedImage(1,1,BufferedImage.TYPE_INT_ARGB).createGraphics();
        for (int w = 0; w < 100; w++) for (GameObject o : objs) {
            ArrayList<ScriptObject> scripts = o.getGameObjectScripts();
            if (scripts != null) for (ScriptObject sc : scripts) sc.Render(fakeG2, o);
        }
        long s = System.nanoTime(); for (int i = 0; i < 1000; i++) for (GameObject o : objs) {
            ArrayList<ScriptObject> scripts = o.getGameObjectScripts();
            if (scripts != null) for (ScriptObject sc : scripts) sc.Render(fakeG2, o);
        } long e = System.nanoTime(); fakeG2.dispose();
        report("SceneRender script iterate + Render (100 objs)", 1000, s, e); passed++;
    }

    private void benchSceneRenderCameraXform() {
        Camera cam = new Camera(800, 600); Camera.setCurrent(cam);
        BufferedImage tgt = new BufferedImage(800, 600, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g2 = tgt.createGraphics();
        for (int i = 0; i < WARMUP; i++) { cam.applyTransform(g2); cam.restoreTransform(g2); }
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) { cam.applyTransform(g2); cam.restoreTransform(g2); } long e = System.nanoTime();
        g2.dispose(); report("Camera apply+restore transform", ITERATIONS, s, e); passed++;
    }

    // ==========================================
    //  SHADOW / LIGHT GEOMETRY
    // ==========================================

    private void benchShadowPoly4Edges() {
        Camera cam = new Camera(800,600); Camera.setCurrent(cam); cam.setZoom(1f);
        // Measure building shadow polys for 1 AABB (4 edges)
        List<Path2D.Float> polys = new ArrayList<>();
        // call via reflection-like approach: measure 4-edge AABB shadow construction
        float lx=400, ly=300, bx=100, by=100, bw=50, bh=50;
        // Just measure the edge dot product + polygon creation for 4 edges
        for (int w = 0; w < WARMUP; w++) {
            polys.clear();
            // Top edge
            float mx = (bx + bx+bw)*0.5f, my = (by + by)*0.5f;
            float dx = lx - mx, dy = ly - my;
            if (dx*0 + dy*(-1) < 0) { Path2D.Float p = new Path2D.Float(); p.moveTo(bx,by); p.lineTo(bx+bw,by); p.closePath(); polys.add(p); }
            // Right edge
            mx = (bx+bw + bx+bw)*0.5f; my = (by + by+bh)*0.5f;
            dx = lx - mx; dy = ly - my;
            if (dx*1 + dy*0 < 0) { Path2D.Float p = new Path2D.Float(); p.moveTo(bx+bw,by); p.lineTo(bx+bw,by+bh); p.closePath(); polys.add(p); }
            // Bottom edge
            mx = (bx+bw + bx)*0.5f; my = (by+bh + by+bh)*0.5f;
            dx = lx - mx; dy = ly - my;
            if (dx*0 + dy*1 < 0) { Path2D.Float p = new Path2D.Float(); p.moveTo(bx+bw,by+bh); p.lineTo(bx,by+bh); p.closePath(); polys.add(p); }
            // Left edge
            mx = (bx + bx)*0.5f; my = (by+bh + by)*0.5f;
            dx = lx - mx; dy = ly - my;
            if (dx*(-1) + dy*0 < 0) { Path2D.Float p = new Path2D.Float(); p.moveTo(bx,by+bh); p.lineTo(bx,by); p.closePath(); polys.add(p); }
        }
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) {
            polys.clear();
            float ex=100, ey=100, ew=50, eh=50;
            Path2D.Float p = new Path2D.Float(); p.moveTo(ex,ey); p.lineTo(ex+ew,ey); p.closePath(); polys.add(p);
            p = new Path2D.Float(); p.moveTo(ex+ew,ey); p.lineTo(ex+ew,ey+eh); p.closePath(); polys.add(p);
            p = new Path2D.Float(); p.moveTo(ex+ew,ey+eh); p.lineTo(ex,ey+eh); p.closePath(); polys.add(p);
            p = new Path2D.Float(); p.moveTo(ex,ey+eh); p.lineTo(ex,ey); p.closePath(); polys.add(p);
        } long e = System.nanoTime();
        report("Light shadow poly 4 edges (Path2D alloc)", ITERATIONS, s, e); passed++;
    }

    private void benchShadowPoly20Colliders() {
        Camera cam = new Camera(800,600); Camera.setCurrent(cam); cam.setZoom(1f);
        List<Path2D.Float> polys = new ArrayList<>(); float lx=400, ly=300, extrude=10000f;
        // Simulate 20 AABBs
        for (int w = 0; w < 100; w++) { polys.clear(); for (int c = 0; c < 20; c++) {
            float bx=c*40+10, by=c*30+10, bw=30;
            Path2D.Float p = new Path2D.Float(); p.moveTo(bx,by); p.lineTo(bx+bw,by); p.lineTo(lx+extrude,ly+extrude); p.closePath(); polys.add(p);
        }}
        long s = System.nanoTime(); for (int i = 0; i < 1000; i++) { polys.clear(); for (int c = 0; c < 20; c++) {
            float bx=c*40, by=c*30, bw=30;
            Path2D.Float p = new Path2D.Float(); p.moveTo(bx,by); p.lineTo(bx+bw,by); p.lineTo(lx+extrude,ly+extrude); p.closePath(); polys.add(p);
        }} long e = System.nanoTime();
        report("Light shadow poly 20 colliders", 1000, s, e); passed++;
    }

    private void benchAreaSubtract1() {
        Ellipse2D.Float circle = new Ellipse2D.Float(0,0,400,400);
        Path2D.Float poly = new Path2D.Float(); poly.moveTo(100,100); poly.lineTo(200,100); poly.lineTo(200,200); poly.closePath();
        for (int w = 0; w < 100; w++) { Area a = new Area(circle); a.subtract(new Area(poly)); }
        long s = System.nanoTime(); for (int i = 0; i < 1000; i++) { Area a = new Area(circle); a.subtract(new Area(poly)); } long e = System.nanoTime();
        report("Area subtract 1 polygon (1000 iter)", 1000, s, e); passed++;
    }

    private void benchAreaSubtract10() {
        Ellipse2D.Float circle = new Ellipse2D.Float(0,0,400,400);
        ArrayList<Path2D.Float> polys = new ArrayList<>();
        for (int c = 0; c < 10; c++) { Path2D.Float p = new Path2D.Float(); p.moveTo(c*40,100); p.lineTo(c*40+30,100); p.lineTo(c*40+15,150); p.closePath(); polys.add(p); }
        for (int w = 0; w < 50; w++) { Area a = new Area(circle); for (Path2D.Float p : polys) a.subtract(new Area(p)); }
        long s = System.nanoTime(); for (int i = 0; i < 500; i++) { Area a = new Area(circle); for (Path2D.Float p : polys) a.subtract(new Area(p)); } long e = System.nanoTime();
        report("Area subtract 10 polygons (500 iter)", 500, s, e); passed++;
    }

    private void benchRadialGradientPaint() {
        Point2D.Float center = new Point2D.Float(400,300); float radius = 200;
        float[] dist = {0,1}; Color[] colors = {new Color(255,255,255,255), new Color(255,255,255,0)};
        for (int w = 0; w < WARMUP; w++) new RadialGradientPaint(center, radius, dist, colors, CycleMethod.NO_CYCLE);
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) new RadialGradientPaint(center, radius, dist, colors, CycleMethod.NO_CYCLE); long e = System.nanoTime();
        report("RadialGradientPaint create", ITERATIONS, s, e); passed++;
    }

    private void benchShadowPolyTilemap() {
        // Simulate tilemap shadow building: 20x20 grid, ~50% blocked
        int W=20,H=20; boolean[][] collision = new boolean[W][H];
        for (int x=0;x<W;x++) for (int y=0;y<H;y++) collision[x][y] = (x+y)%3==0;
        List<Path2D.Float> polys = new ArrayList<>();
        float lx=160, ly=160, radius=200;
        int tw=16, th=16;
        int minCol=Math.max(0,(int)Math.floor((lx-radius)/tw)), maxCol=Math.min(W-1,(int)Math.floor((lx+radius-1)/tw));
        int minRow=Math.max(0,(int)Math.floor((ly-radius)/th)), maxRow=Math.min(H-1,(int)Math.floor((ly+radius-1)/th));
        // Warmup: run the run-length loop
        for (int w = 0; w < 50; w++) {
            polys.clear();
            boolean[][] consumed = new boolean[maxCol-minCol+1][maxRow-minRow+1];
            for (int row = minRow; row <= maxRow; row++) {
                int runStart = -1;
                for (int col = minCol; col <= maxCol+1; col++) {
                    boolean blocked = col <= maxCol && col < collision.length && row < collision[col].length && collision[col][row];
                    int lc=col-minCol, lr=row-minRow;
                    if (blocked && col <= maxCol && consumed[lc][lr]) { runStart = -1; continue; }
                    if (blocked && runStart == -1) runStart = col;
                    else if (!blocked && runStart != -1) {
                        int runEnd = col-1;
                        Path2D.Float p = new Path2D.Float(); p.moveTo(runStart*tw,row*th); p.lineTo((runEnd+1)*tw,row*th); p.closePath(); polys.add(p);
                        runStart = -1;
                    }
                }
            }
        }
        long s = System.nanoTime(); for (int i = 0; i < 500; i++) {
            polys.clear();
            boolean[][] consumed = new boolean[maxCol-minCol+1][maxRow-minRow+1];
            for (int row = minRow; row <= maxRow; row++) {
                int runStart = -1;
                for (int col = minCol; col <= maxCol+1; col++) {
                    boolean blocked = col <= maxCol && col < collision.length && row < collision[col].length && collision[col][row];
                    int lc=col-minCol, lr=row-minRow;
                    if (blocked && col <= maxCol && consumed[lc][lr]) { runStart = -1; continue; }
                    if (blocked && runStart == -1) runStart = col;
                    else if (!blocked && runStart != -1) {
                        int runEnd = col-1;
                        Path2D.Float p = new Path2D.Float(); p.moveTo(runStart*tw,row*th); p.lineTo((runEnd+1)*tw,row*th); p.closePath(); polys.add(p);
                        runStart = -1;
                    }
                }
            }
        } long e = System.nanoTime();
        report("Light shadow tilemap (20x20, run-length)", 500, s, e); passed++;
    }

    private void benchFullRenderLightWithGeo() {
        // Measure the full geometry clip + 2-pass gradient fill (no screen rendering)
        Camera cam = new Camera(800,600); Camera.setCurrent(cam); cam.setZoom(1);
        LightComponent light = new LightComponent(); light.radius=200; light.intensity=1; light.color=Color.WHITE; light.castShadows=true;
        BufferedImage lb = new BufferedImage(800,600,BufferedImage.TYPE_INT_ARGB); Graphics2D lg = lb.createGraphics();
        Ellipse2D.Float circle = new Ellipse2D.Float(200,100,400,400);
        Path2D.Float poly = new Path2D.Float(); poly.moveTo(300,250); poly.lineTo(350,250); poly.lineTo(300,300); poly.closePath();
        Point2D.Float center = new Point2D.Float(400,300); float[] dist={0,1};
        Color[] cols = {new Color(255,255,255,128),new Color(255,255,255,0)};
        for (int w = 0; w < 50; w++) {
            lg.setComposite(java.awt.AlphaComposite.Clear); lg.fillRect(0,0,800,600);
            lg.setComposite(java.awt.AlphaComposite.SrcOver);
            Area mask = new Area(circle); mask.subtract(new Area(poly));
            lg.setClip(mask);
            lg.setPaint(new RadialGradientPaint(center,200,dist,cols,CycleMethod.NO_CYCLE));
            lg.fillRect(200,100,400,400);
            lg.setClip(null);
        }
        long s = System.nanoTime(); for (int i = 0; i < 500; i++) {
            lg.setComposite(java.awt.AlphaComposite.Clear); lg.fillRect(0,0,800,600);
            lg.setComposite(java.awt.AlphaComposite.SrcOver);
            Area mask = new Area(circle); mask.subtract(new Area(poly));
            lg.setClip(mask);
            lg.setPaint(new RadialGradientPaint(center,200,dist,cols,CycleMethod.NO_CYCLE));
            lg.fillRect(200,100,400,400);
            lg.setClip(null);
        } long e = System.nanoTime(); lg.dispose();
        report("Light renderWithGeometry (clip+gradient)", 500, s, e); passed++;
    }

    private void benchGetEntriesInRadius() {
        CollisionSystem cs = new CollisionSystem();
        Camera cam = new Camera(800,600); Camera.setCurrent(cam); cam.setZoom(1);
        for (int i = 0; i < 20; i++) {
            GameObject o = new GameObject(i*30,i*30,"C"+i);
            cs.registerCollider(o, new BoundingBox(i*30,i*30,50,50));
        }
        for (int w = 0; w < 100; w++) cs.getEntriesInRadius(200,200,150);
        long s = System.nanoTime(); for (int i = 0; i < 1000; i++) cs.getEntriesInRadius(200,200,150); long e = System.nanoTime();
        report("Light getEntriesInRadius (20 colliders, 150r)", 1000, s, e); passed++;
    }

    // ==========================================
    //  PARTICLE HEAVY
    // ==========================================

    private void benchParticleEmit1000() {
        ParticleConfig cfg = new ParticleConfig(); cfg.lifetimeMin=1; cfg.lifetimeMax=2; cfg.speedMin=50; cfg.speedMax=100;
        ParticleEmitter.clear(); for(int i=0;i<10;i++) { ParticleEmitter.emitBurst(cfg,1000,0,0); ParticleEmitter.clear(); }
        long s=System.nanoTime(); for(int i=0;i<500;i++) { ParticleEmitter.emitBurst(cfg,1000,0,0); ParticleEmitter.clear(); } long e=System.nanoTime();
        report("Particle emitBurst 1000",500,s,e); passed++;
    }

    private void benchParticleSimulate2000() {
        ParticleConfig cfg = new ParticleConfig(); cfg.lifetimeMin=10; cfg.lifetimeMax=10; cfg.speedMin=5; cfg.speedMax=5;
        ParticleEmitter.clear(); ParticleEmitter.emitBurst(cfg,2000,0,0);
        for(int i=0;i<50;i++) ParticleEmitter.update(1f/60f);
        long s=System.nanoTime(); for(int i=0;i<1000;i++) ParticleEmitter.update(1f/60f); long e=System.nanoTime(); ParticleEmitter.clear();
        report("Particle simulate 2000 x1 tick",1000,s,e); passed++;
    }

    private void benchParticleRender2000() {
        int N=2000; Random r=new Random(42); float[] xs=new float[N],ys=new float[N],sizes=new float[N],alphas=new float[N];
        int[] colors=new int[N],shapes=new int[N];
        for(int i=0;i<N;i++){xs[i]=r.nextFloat()*800;ys[i]=r.nextFloat()*600;sizes[i]=r.nextFloat()*8+2;colors[i]=0xFFFFFFFF;alphas[i]=1;shapes[i]=0;}
        ParticleSnapshot snap=new ParticleSnapshot(xs,ys,sizes,colors,alphas,shapes,N);
        BufferedImage tgt=new BufferedImage(800,600,BufferedImage.TYPE_INT_ARGB); Graphics2D g2=tgt.createGraphics();
        for(int i=0;i<20;i++) ParticleRenderer.renderBuffer(g2,snap,0,0,1,0,0,800,600);
        long s=System.nanoTime(); for(int i=0;i<200;i++) ParticleRenderer.renderBuffer(g2,snap,0,0,1,0,0,800,600); long e=System.nanoTime(); g2.dispose();
        report("Particle render 2000 CIRCLE 800x600",200,s,e); passed++;
    }

    private void benchParticleRender2000Square() {
        int N=2000; Random r=new Random(42); float[] xs=new float[N],ys=new float[N],sizes=new float[N],alphas=new float[N];
        int[] colors=new int[N],shapes=new int[N];
        for(int i=0;i<N;i++){xs[i]=r.nextFloat()*800;ys[i]=r.nextFloat()*600;sizes[i]=r.nextFloat()*8+2;colors[i]=0xFFFFFFFF;alphas[i]=1;shapes[i]=1;}
        ParticleSnapshot snap=new ParticleSnapshot(xs,ys,sizes,colors,alphas,shapes,N);
        BufferedImage tgt=new BufferedImage(800,600,BufferedImage.TYPE_INT_ARGB); Graphics2D g2=tgt.createGraphics();
        for(int i=0;i<20;i++) ParticleRenderer.renderBuffer(g2,snap,0,0,1,0,0,800,600);
        long s=System.nanoTime(); for(int i=0;i<200;i++) ParticleRenderer.renderBuffer(g2,snap,0,0,1,0,0,800,600); long e=System.nanoTime(); g2.dispose();
        report("Particle render 2000 SQUARE 800x600",200,s,e); passed++;
    }

    private void benchParticleRender2000Diamond() {
        int N=2000; Random r=new Random(42); float[] xs=new float[N],ys=new float[N],sizes=new float[N],alphas=new float[N];
        int[] colors=new int[N],shapes=new int[N];
        for(int i=0;i<N;i++){xs[i]=r.nextFloat()*800;ys[i]=r.nextFloat()*600;sizes[i]=r.nextFloat()*8+2;colors[i]=0xFFFFFFFF;alphas[i]=1;shapes[i]=2;}
        ParticleSnapshot snap=new ParticleSnapshot(xs,ys,sizes,colors,alphas,shapes,N);
        BufferedImage tgt=new BufferedImage(800,600,BufferedImage.TYPE_INT_ARGB); Graphics2D g2=tgt.createGraphics();
        for(int i=0;i<20;i++) ParticleRenderer.renderBuffer(g2,snap,0,0,1,0,0,800,600);
        long s=System.nanoTime(); for(int i=0;i<200;i++) ParticleRenderer.renderBuffer(g2,snap,0,0,1,0,0,800,600); long e=System.nanoTime(); g2.dispose();
        report("Particle render 2000 DIAMOND 800x600",200,s,e); passed++;
    }

    private void benchParticleRender5000() {
        int N=5000; Random r=new Random(42); float[] xs=new float[N],ys=new float[N],sizes=new float[N],alphas=new float[N];
        int[] colors=new int[N],shapes=new int[N];
        for(int i=0;i<N;i++){xs[i]=r.nextFloat()*800;ys[i]=r.nextFloat()*600;sizes[i]=r.nextFloat()*8+2;colors[i]=0xFFFFFFFF;alphas[i]=1;shapes[i]=0;}
        ParticleSnapshot snap=new ParticleSnapshot(xs,ys,sizes,colors,alphas,shapes,N);
        BufferedImage tgt=new BufferedImage(800,600,BufferedImage.TYPE_INT_ARGB); Graphics2D g2=tgt.createGraphics();
        for(int i=0;i<20;i++) ParticleRenderer.renderBuffer(g2,snap,0,0,1,0,0,800,600);
        long s=System.nanoTime(); for(int i=0;i<100;i++) ParticleRenderer.renderBuffer(g2,snap,0,0,1,0,0,800,600); long e=System.nanoTime(); g2.dispose();
        report("Particle render 5000 CIRCLE 800x600",100,s,e); passed++;
    }

    private void benchParticleCompact() {
        // Simulate compaction: array of 1000, kill 500, measure compact loop
        float[] px = new float[1000], py = new float[1000], plife = new float[1000];
        int count = 1000;
        for (int i = 0; i < count; i++) { px[i]=i; py[i]=i; plife[i] = (i%2==0) ? 0f : 1f; } // half dead
        for (int w = 0; w < 100; w++) {
            int writeIdx = 0; float dt = 0.5f;
            for (int i = 0; i < count; i++) { float life = plife[i]-dt; if (life <= 0) continue; plife[i]=life; px[writeIdx]=px[i]; py[writeIdx]=py[i]; writeIdx++; }
            count = writeIdx;
        }
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) {
            int writeIdx = 0; float dt = 0.5f;
            for (int j = 0; j < count; j++) { float life = plife[j]-dt; if (life <= 0) continue; plife[j]=life; px[writeIdx]=px[j]; py[writeIdx]=py[j]; writeIdx++; }
        } long e = System.nanoTime();
        report("Particle SoA compaction 1000->500", ITERATIONS, s, e); passed++;
    }

    private void benchParticleSpawnDrain() {
        // Measure draining spawn queue items into arrays
        float[][] spawns = new float[1000][12];
        for (int i = 0; i < 1000; i++) { for (int j = 0; j < 12; j++) spawns[i][j]=j; }
        @SuppressWarnings("unused")
        float guard = spawns[999][11] + 1;
        for (int w = 0; w < 50; w++) {
            @SuppressWarnings("unused")
            int idx = 0;
            for (int k = 0; k < 1000; k++) { idx++; }
        }
        long s = System.nanoTime(); for (int i = 0; i < 500; i++) {
            @SuppressWarnings("unused")
            int idx = 0;
            for (int k = 0; k < 1000; k++) { idx++; }
        } long e = System.nanoTime();
        report("Particle spawn drain 1000 (loop overhead)", 500, s, e); passed++;
    }

    // ==========================================
    //  CAMERA HEAVY
    // ==========================================

    private void benchCameraWorldToScreen() {
        Camera cam = new Camera(800,600); Camera.setCurrent(cam); cam.setZoom(1);
        for (int i = 0; i < WARMUP; i++) cam.worldToScreenX(400);
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) { cam.worldToScreenX(400); cam.worldToScreenY(300); } long e = System.nanoTime();
        report("Camera worldToScreen x+y", ITERATIONS, s, e); passed++;
    }

    private void benchCameraScreenToWorld() {
        Camera cam = new Camera(800,600); Camera.setCurrent(cam); cam.setZoom(1);
        for (int i = 0; i < WARMUP; i++) cam.screenToWorldX(400);
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) { cam.screenToWorldX(400); cam.screenToWorldY(300); } long e = System.nanoTime();
        report("Camera screenToWorld x+y", ITERATIONS, s, e); passed++;
    }

    private void benchCameraViewBounds() {
        Camera cam = new Camera(800,600); Camera.setCurrent(cam);
        for (int i = 0; i < WARMUP; i++) cam.getViewBounds();
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) cam.getViewBounds(); long e = System.nanoTime();
        report("Camera getViewBounds()", ITERATIONS, s, e); passed++;
    }

    private void benchCameraFollowClamp() {
        Camera cam = new Camera(800,600); Camera.setCurrent(cam);
        GameObject target = new GameObject(500,400,"T"); cam.setFollowTarget(target);
        cam.setBounds(0,0,1600,1200); EngineContext.setDeltaSec(1f/60f);
        for (int i = 0; i < WARMUP; i++) cam.update();
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) cam.update(); long e = System.nanoTime();
        report("Camera follow + clamp update", ITERATIONS, s, e); passed++;
    }

    // ==========================================
    //  COLLISION HEAVY
    // ==========================================

    private void benchCollisionMoveSlide() {
        CollisionSystem cs = new CollisionSystem(); Camera.setCurrent(new Camera(800,600));
        // Wall object blocking
        GameObject wall = new GameObject(200,0,"Wall"); cs.registerCollider(wall, new BoundingBox(200,0,20,600));
        GameObject mover = new GameObject(100,100,"Mover");
        UIColliderComponent coll = new UIColliderComponent(); coll.width=40; coll.height=40; mover.Add_Script(coll);
        cs.registerCollider(mover, new BoundingBox(100,100,40,40));
        for (int w = 0; w < 100; w++) { cs.moveAndCollide(mover, 5, 0); mover.setGameObject_XPos(100); cs.syncColliderPosition(mover); }
        long s = System.nanoTime(); for (int i = 0; i < 1000; i++) { cs.moveAndCollide(mover, 5, 0); mover.setGameObject_XPos(100); cs.syncColliderPosition(mover); } long e = System.nanoTime();
        report("Collision moveAndCollide slide (1 wall)", 1000, s, e); passed++;
    }

    private void benchCollisionOverlap50() {
        CollisionSystem cs = new CollisionSystem();
        for (int i = 0; i < 50; i++) { GameObject o = new GameObject(i*10,i*10,"C"+i); cs.registerCollider(o, new BoundingBox(i*10,i*10,40,40)); }
        GameObject query = new GameObject(100,100,"Q"); cs.registerCollider(query, new BoundingBox(100,100,40,40));
        for (int w = 0; w < 100; w++) cs.getOverlapping(query);
        long s = System.nanoTime(); for (int i = 0; i < 1000; i++) cs.getOverlapping(query); long e = System.nanoTime();
        report("Collision getOverlapping (50 entries)", 1000, s, e); passed++;
    }

    private void benchCollisionQueryBox50() {
        CollisionSystem cs = new CollisionSystem();
        for (int i = 0; i < 50; i++) { GameObject o = new GameObject(i*10,i*10,"C"+i); cs.registerCollider(o, new BoundingBox(i*10,i*10,40,40)); }
        BoundingBox qBox = new BoundingBox(0,0,200,200);
        for (int w = 0; w < 100; w++) cs.queryBox(qBox);
        long s = System.nanoTime(); for (int i = 0; i < 1000; i++) cs.queryBox(qBox); long e = System.nanoTime();
        report("Collision queryBox (50 entries)", 1000, s, e); passed++;
    }

    private void benchSpatialGrid200Entries() {
        SpatialGrid grid = new SpatialGrid(64);
        for (int i = 0; i < 200; i++) { GameObject o = new GameObject(i*30,i*30,"Q"+i); grid.bin(new ColliderEntry(o,new BoundingBox(i*30,i*30,50,50),false)); }
        BoundingBox q = new BoundingBox(0,0,800,600);
        for (int w = 0; w < 20; w++) grid.getEntriesInRange(q);
        long s = System.nanoTime(); for (int i = 0; i < 1000; i++) grid.getEntriesInRange(q); long e = System.nanoTime();
        report("SpatialGrid query 200 entries", 1000, s, e); passed++;
    }

    // ==========================================
    //  GAMEOBJECT HEAVY
    // ==========================================

    private void benchGameObjectFlatten100() {
        // Build a hierarchy of 100 objects: 10 roots each with 9 children
        Scene scene = new Scene(); scene.setName("Bench");
        for (int r = 0; r < 10; r++) {
            GameObject root = new GameObject(r*100,0,"Root"+r);
            for (int c = 0; c < 9; c++) {
                GameObject child = new GameObject(c*20,20,"Child"+r+"_"+c);
                root.addChild(child);
            }
            scene.Add_GameObjects(root);
        }
        for (int w = 0; w < 100; w++) scene.getAllGameObjectsFlat();
        long s = System.nanoTime(); for (int i = 0; i < 1000; i++) scene.getAllGameObjectsFlat(); long e = System.nanoTime();
        report("GameObject flatten hierarchy (100)", 1000, s, e); passed++;
    }

    private void benchGameObjectFind200() {
        Scene scene = new Scene(); scene.setName("Bench");
        for (int i = 0; i < 200; i++) scene.Add_GameObjects(new GameObject(i*10,i*10,"Obj"+i));
        for (int w = 0; w < 100; w++) scene.findGameObject("Obj199");
        long s = System.nanoTime(); for (int i = 0; i < 1000; i++) scene.findGameObject("Obj199"); long e = System.nanoTime();
        report("GameObject Find by name (200 objs, last)", 1000, s, e); passed++;
    }

    private void benchSendMessage() {
        GameObject obj = new GameObject(0,0,"Msg");
        obj.Add_Script(new DummyScript());
        for (int w = 0; w < 100; w++) obj.SendMessage("nonexistentMethod", 42);
        long s = System.nanoTime(); for (int i = 0; i < 1000; i++) obj.SendMessage("nonexistentMethod", 42); long e = System.nanoTime();
        report("GameObject SendMessage (miss, refl)", 1000, s, e); passed++;
    }

    // ==========================================
    //  MATH HEAVY
    // ==========================================

    private void benchMathDistance() {
        float acc = 0; for (int i = 0; i < WARMUP; i++) acc += MathUtils.distance(0,0,3,4);
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) acc += MathUtils.distance(0,0,3,4); long e = System.nanoTime();
        if (acc > -1) {} report("MathUtils.distance (3-4-5)", ITERATIONS, s, e); passed++;
    }

    private void benchMathClamp() {
        float acc = 0; for (int i = 0; i < WARMUP; i++) acc += MathUtils.clamp(5,0,10);
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) acc += MathUtils.clamp(5,0,10); long e = System.nanoTime();
        if (acc > -1) {} report("MathUtils.clamp (mid range)", ITERATIONS, s, e); passed++;
    }

    // ==========================================
    //  NEW SUBSYSTEM BENCHMARKS
    // ==========================================

    private void benchScreenShake() {
        ScreenShake.stop();
        for (int i = 0; i < 100; i++) { ScreenShake.shake(5f, 0.5f); ScreenShake.update(0.016f); }
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) { ScreenShake.shake(5f, 0.5f); ScreenShake.update(0.016f); } long e = System.nanoTime();
        ScreenShake.stop();
        report("ScreenShake shake + update", ITERATIONS, s, e); passed++;
    }

    private void benchEasingBounce() {
        float acc = 0; for (int i = 0; i < WARMUP; i++) acc += EasingFunctions.easeOutBounce(0.5f);
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) acc += EasingFunctions.easeOutBounce(0.5f); long e = System.nanoTime();
        if (acc > -1) {} report("EasingFunctions.easeOutBounce", ITERATIONS, s, e); passed++;
    }

    private void benchObjectPool() {
        ObjectPool<GameObject> pool = new ObjectPool<>(() -> new GameObject(0,0,"P"), 10);
        for (int w = 0; w < 100; w++) { GameObject o = pool.request(); pool.returnObject(o); }
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) { GameObject o = pool.request(); pool.returnObject(o); } long e = System.nanoTime();
        report("ObjectPool request + return", ITERATIONS, s, e); passed++;
    }

    private void benchSceneSerializer() {
        // Measure serialization of a small scene object
        Scene scene = new Scene(); scene.setName("Bench");
        for (int i = 0; i < 10; i++) {
            GameObject obj = new GameObject(i*10,i*10,"Obj"+i);
            obj.Add_Script(new SpriteComponent());
            scene.Add_GameObjects(obj);
        }
        com.google.gson.Gson gson = ScriptObjectAdapter.createGson(true);
        gson.toJson(scene);
        for (int w = 0; w < 50; w++) { gson.toJson(scene); }
        long s = System.nanoTime(); for (int i = 0; i < 500; i++) { gson.toJson(scene); } long e = System.nanoTime();
        report("SceneSerializer JSON toJson (10 objs)", 500, s, e); passed++;
    }

    private void benchInputManager() {
        InputManager im = new InputManager(); InputManager.setCurrent(im);
        for (int w = 0; w < 100; w++) { boolean b = im.isKeyDown(java.awt.event.KeyEvent.VK_SPACE); if (b) {} }
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) { boolean b = im.isKeyDown(java.awt.event.KeyEvent.VK_SPACE); if (b) {} } long e = System.nanoTime();
        report("InputManager isKeyDown (miss)", ITERATIONS, s, e); passed++;
    }

    // ==========================================
    //  NETWORKING BENCHMARKS (added for Bug 5)
    // ==========================================

    private void benchNetIdHashMap() {
        // Simulate HashMap lookup: 200 entities, 1000 lookups per iteration
        java.util.HashMap<Integer, GameObject> map = new java.util.HashMap<>();
        for (int i = 1; i <= 200; i++) {
            GameObject go = new GameObject(i*10, i*10, "NetObj" + i);
            map.put(i, go);
        }
        // Warmup
        for (int w = 0; w < 1000; w++) {
            GameObject hit = map.get(42);
            if (hit != null) {} // prevent dead-code elimination
        }
        long s = System.nanoTime();
        for (int i = 0; i < ITERATIONS; i++) {
            for (int id = 1; id <= 200; id++) {
                GameObject hit = map.get(id);
                if (hit != null) {}
            }
        }
        long e = System.nanoTime();
        report("NetId HashMap O(1) lookup (200 lookups per iter)", ITERATIONS, s, e);
        passed++;
    }

    private void benchNetIdLinearScan() {
        // Simulate old O(N) linear scan for comparison: 200 objects, scan for each netId
        java.util.ArrayList<GameObject> objs = new java.util.ArrayList<>();
        for (int i = 1; i <= 200; i++) {
            GameObject go = new GameObject(i*10, i*10, "NetObj" + i);
            engine.net.NetworkIdentity ni = new engine.net.NetworkIdentity();
            ni.netId = i;
            go.Add_Script(ni);
            objs.add(go);
        }
        // Warmup
        for (int w = 0; w < 100; w++) {
            for (int id = 1; id <= 10; id++) {
                for (GameObject go : objs) {
                    engine.net.NetworkIdentity ni = go.GetComponent(engine.net.NetworkIdentity.class);
                    if (ni != null && ni.netId == id) break;
                }
            }
        }
        // Measure: for 20 target netIds, scan all 200 objects each
        final int SEARCH_TARGETS = 20;
        long s = System.nanoTime();
        for (int i = 0; i < 5000; i++) {
            for (int t = 0; t < SEARCH_TARGETS; t++) {
                int targetId = (t * 10 + 1) % 200 + 1;
                for (GameObject go : objs) {
                    engine.net.NetworkIdentity ni = go.GetComponent(engine.net.NetworkIdentity.class);
                    if (ni != null && ni.netId == targetId) break;
                }
            }
        }
        long e = System.nanoTime();
        report("NetId linear O(N) scan (20 targets, 200 objs)", 5000, s, e);
        passed++;
    }

    private void benchAnimationComponent() {
        // Measure AnimationComponent clip lookup and frame advance
        components.AnimationComponent anim = new components.AnimationComponent();
        anim.addClipFromGrid("walk", 0, 0, 4, 32, 32, 0.1f, true);
        anim.play("walk");
        GameObject obj = new GameObject(0,0,"A"); obj.Add_Script(anim);
        for (int w = 0; w < 100; w++) { anim.Update(obj); }
        long s = System.nanoTime(); for (int i = 0; i < ITERATIONS; i++) { anim.Update(obj); } long e = System.nanoTime();
        report("AnimationComponent frame advance", ITERATIONS, s, e); passed++;
    }

    // ==========================================
    //  REPORTING
    // ==========================================

    private void report(String label, int iterations, long startNanos, long endNanos) {
        long totalNs = endNanos - startNanos;
        double avgNs = (double) totalNs / iterations;
        double totalMs = totalNs / 1_000_000.0;
        double throughput = 1_000_000_000.0 / avgNs;
        String line = String.format("  %s: %,d iter in %.2f ms (avg %.1f ns/call, %,.0f calls/sec)", label, iterations, totalMs, avgNs, throughput);
        if (avgNs > 500) line += "  *** SLOW ***";
        results.add(line);
    }

    // ==========================================
    //  HELPERS
    // ==========================================

    private static class DummyScript implements ScriptObject {
        @Override public int getRenderOrder() { return 0; }
        @Override public int getExecutionOrder() { return 0; }
        @Override public void Update(GameObject p) {}
        @Override public void Render(Graphics2D g2, GameObject p) {}
    }

    private static class ParticleEffectBench implements ScriptObject {
        @Override public int getRenderOrder() { return 10; }
        @Override public int getExecutionOrder() { return -5; }
        @Override public void Update(GameObject p) {}
        @Override public void Render(Graphics2D g2, GameObject p) {}
    }
}