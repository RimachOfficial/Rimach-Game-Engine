package testScripts;

import java.awt.image.BufferedImage;

import components.AnimationComponent;
import components.CameraFollowComponent;
import components.FollowParentTransform;
import components.SpriteComponent;
import components.TilemapComponent;
import components.UIButtonComponent;
import components.UIChatBoxComponent;
import components.UIColliderComponent;
import components.UILabelComponent;
import components.UIShapeComponent;
import components.ParticleEffectComponent;
import engine.GameObject;
import engine.ParticleEmitter;
import engine.math.BoundingBox;
import java.util.ArrayList;
import java.util.List;

/**
 * Automated test for {@code src/components/} native components.
 * <p>
 * Tests field defaults, state transitions, and pure-logic methods
 * on all 10 components (Animation, CameraFollow, FollowParentTransform,
 * Sprite, Tilemap, UIButton, UIChatBox, UICollider, UILabel, UIShape).
 * </p>
 *
 * <p>Usage from TestRunner:
 * <pre>{@code
 * TestComponents test = new TestComponents();
 * test.run();
 * List<String> results = test.getResults();
 * }</pre>
 * </p>
 */
public class TestComponents {

    private final List<String> results = new ArrayList<>();
    private int passed = 0;
    private int failed = 0;

    /**
     * Runs all components test cases and collects results.
     */
    public void run() {
        results.add("=== TestComponents ===");

        // AnimationComponent
        testAnimationComponent_Defaults();
        testAnimationComponent_AddClipAndPlay();
        testAnimationComponent_AddClipFromGrid();
        testAnimationComponent_Stop();
        testAnimationComponent_PlayUnknownClip();
        testAnimationComponent_AnimationClipConstructor();

        // CameraFollowComponent
        testCameraFollowComponent_Defaults();

        // FollowParentTransform
        testFollowParentTransform_Defaults();
        testFollowParentTransform_RecalculateOffset();
        testFollowParentTransform_RecalculateOffsetNoParent();

        // SpriteComponent
        testSpriteComponent_Defaults();

        // TilemapComponent
        testTilemapComponent_Defaults();
        testTilemapComponent_EmptyFile();
        testTilemapComponent_CoordinateConversions();
        testTilemapComponent_CollisionGridIsBuiltOncePerMap();
        testTilemapComponent_StillMapIsDrawnFromPreparedChunks();
        testTilemapComponent_ChunksLookLikeTiles();
        testTilemapComponent_ReloadRebuildsChunks();

        // UIButtonComponent
        testUIButtonComponent_Defaults();

        // UIChatBoxComponent
        testUIChatBoxComponent_Defaults();

        // UIColliderComponent
        testUIColliderComponent_Defaults();
        testUIColliderComponent_BoundingBox();
        testUIColliderComponent_BoundingBoxNullParent();

        // UILabelComponent
        testUILabelComponent_Defaults();

        // UIShapeComponent
        testUIShapeComponent_Defaults();

        // ParticleEffectComponent
        testParticleEffectComponent_Defaults();
        testParticleEffectComponent_BuildConfig();
        testParticleEffectComponent_EmitBurst();
        testParticleEffectComponent_EmitDirectional();

        results.add("Passed: " + passed + "/" + (passed + failed));
    }

    /**
     * Returns the collected test result messages.
     */
    public List<String> getResults() {
        return results;
    }

    // ==========================================
    // AnimationComponent Tests
    // ==========================================

    private void testAnimationComponent_Defaults() {
        AnimationComponent ac = new AnimationComponent();
        assertEqual("AnimationComponent: default currentClip", "", ac.currentClip);
        assertTrue("AnimationComponent: default playing", ac.playing);
        assertEqual("AnimationComponent: default defaultFrameDuration", 0.1f, ac.defaultFrameDuration);
        assertEqual("AnimationComponent: default getClipNames empty", 0, ac.getClipNames().length);
        assertEqual("AnimationComponent: default execution order", -10, ac.getExecutionOrder());
    }

    private void testAnimationComponent_AddClipAndPlay() {
        AnimationComponent ac = new AnimationComponent();
        AnimationComponent.AnimationClip clip = new AnimationComponent.AnimationClip(
            "walk",
            new int[]{0, 32, 64},
            new int[]{0, 0, 0},
            32, 32, 0.1f, true
        );
        ac.addClip(clip);

        assertEqual("AnimationComponent: getClipNames after addClip", 1, ac.getClipNames().length);
        assertEqual("AnimationComponent: clip name matches", "walk", ac.getClipNames()[0]);

        // play() should set currentClip and reset frame index
        ac.play("walk");
        assertEqual("AnimationComponent: currentClip after play", "walk", ac.currentClip);
        assertEqual("AnimationComponent: frame index after play", 0, ac.getCurrentFrameIndex());
        assertTrue("AnimationComponent: isPlaying after play", ac.isPlaying());

        // getClip returns the clip
        AnimationComponent.AnimationClip retrieved = ac.getClip("walk");
        assertNotNull("AnimationComponent: getClip returns non-null", retrieved);
        assertEqual("AnimationComponent: retrieved clip name", "walk", retrieved.name);
    }

    private void testAnimationComponent_AddClipFromGrid() {
        AnimationComponent ac = new AnimationComponent();
        // Create a 3-frame clip starting at grid column 0, row 1, frame width 32, height 32
        ac.addClipFromGrid("attack", 0, 1, 3, 32, 32, 0.15f, false);

        AnimationComponent.AnimationClip clip = ac.getClip("attack");
        assertNotNull("AnimationComponent: clip from grid exists", clip);
        assertEqual("AnimationComponent: grid clip frame count", 3, clip.frameX.length);
        assertEqual("AnimationComponent: grid clip frameX[0]", 0, clip.frameX[0]);
        assertEqual("AnimationComponent: grid clip frameX[1]", 32, clip.frameX[1]);
        assertEqual("AnimationComponent: grid clip frameX[2]", 64, clip.frameX[2]);
        assertEqual("AnimationComponent: grid clip frameY[0]", 32, clip.frameY[0]); // row 1 * 32
        assertEqual("AnimationComponent: grid clip frameWidth", 32, clip.frameWidth);
        assertEqual("AnimationComponent: grid clip frameHeight", 32, clip.frameHeight);
        assertEqual("AnimationComponent: grid clip frameDuration", 0.15f, clip.frameDuration);
        assertFalse("AnimationComponent: grid clip not looping", clip.loop);
    }

    private void testAnimationComponent_Stop() {
        AnimationComponent ac = new AnimationComponent();
        ac.addClip(new AnimationComponent.AnimationClip("idle",
            new int[]{0}, new int[]{0}, 32, 32, 0.1f, true));
        ac.play("idle");
        assertTrue("AnimationComponent: playing before stop", ac.isPlaying());

        ac.stop();
        assertFalse("AnimationComponent: not playing after stop", ac.isPlaying());
    }

    private void testAnimationComponent_PlayUnknownClip() {
        AnimationComponent ac = new AnimationComponent();
        ac.play("nonexistent");
        // Should be a no-op — currentClip remains empty
        assertEqual("AnimationComponent: play unknown clip no-op", "", ac.currentClip);
    }

    private void testAnimationComponent_AnimationClipConstructor() {
        AnimationComponent.AnimationClip clip = new AnimationComponent.AnimationClip(
            "test", new int[]{10, 20}, new int[]{30, 40}, 16, 16, 0.2f, true);
        assertEqual("AnimationClip: name", "test", clip.name);
        assertEqual("AnimationClip: frameX[0]", 10, clip.frameX[0]);
        assertEqual("AnimationClip: frameY[0]", 30, clip.frameY[0]);
        assertEqual("AnimationClip: frameX[1]", 20, clip.frameX[1]);
        assertEqual("AnimationClip: frameY[1]", 40, clip.frameY[1]);
        assertEqual("AnimationClip: frameWidth", 16, clip.frameWidth);
        assertEqual("AnimationClip: frameHeight", 16, clip.frameHeight);
        assertEqual("AnimationClip: frameDuration", 0.2f, clip.frameDuration);
        assertTrue("AnimationClip: loop", clip.loop);
    }

    // ==========================================
    // CameraFollowComponent Tests
    // ==========================================

    private void testCameraFollowComponent_Defaults() {
        CameraFollowComponent cf = new CameraFollowComponent();
        assertTrue("CameraFollowComponent: default followX", cf.followX);
        assertTrue("CameraFollowComponent: default followY", cf.followY);
        assertEqual("CameraFollowComponent: default offsetX", 0f, cf.offsetX);
        assertEqual("CameraFollowComponent: default offsetY", 0f, cf.offsetY);
        assertTrue("CameraFollowComponent: default snapOnStart", cf.snapOnStart);
        assertEqual("CameraFollowComponent: default smoothSpeed", 0f, cf.smoothSpeed);
        assertEqual("CameraFollowComponent: execution order", 100, cf.getExecutionOrder());
    }

    // ==========================================
    // FollowParentTransform Tests
    // ==========================================

    private void testFollowParentTransform_Defaults() {
        FollowParentTransform fpt = new FollowParentTransform();
        assertEqual("FollowParentTransform: default offsetX", 0, fpt.offsetX);
        assertEqual("FollowParentTransform: default offsetY", 0, fpt.offsetY);
        assertEqual("FollowParentTransform: execution order", 100, fpt.getExecutionOrder());
    }

    private void testFollowParentTransform_RecalculateOffset() {
        FollowParentTransform fpt = new FollowParentTransform();
        GameObject parent = new GameObject(100, 200, "Parent");
        GameObject child = new GameObject(150, 250, "Child");

        // Set the parent-child relationship
        parent.addChild(child);

        // Attach the component to the child
        child.Add_Script(fpt);

        // Initial offset: child at (150,250), parent at (100,200) → offset (50,50)
        fpt.recalculateOffset(child);
        assertEqual("FollowParentTransform: offsetX after recalculate", 50, fpt.offsetX);
        assertEqual("FollowParentTransform: offsetY after recalculate", 50, fpt.offsetY);

        // Move child manually and recalculate
        child.setGameObject_XPos(300);
        child.setGameObject_YPos(400);
        fpt.recalculateOffset(child);
        assertEqual("FollowParentTransform: offsetX after child moved", 200, fpt.offsetX);
        assertEqual("FollowParentTransform: offsetY after child moved", 200, fpt.offsetY);
    }

    private void testFollowParentTransform_RecalculateOffsetNoParent() {
        FollowParentTransform fpt = new FollowParentTransform();
        GameObject orphan = new GameObject(50, 50, "Orphan");

        fpt.recalculateOffset(orphan);
        assertEqual("FollowParentTransform: offsetX with no parent", 0, fpt.offsetX);
        assertEqual("FollowParentTransform: offsetY with no parent", 0, fpt.offsetY);
    }

    // ==========================================
    // SpriteComponent Tests
    // ==========================================

    private void testSpriteComponent_Defaults() {
        SpriteComponent sc = new SpriteComponent();
        assertEqual("SpriteComponent: default texturePath", "", sc.texturePath);
        assertEqual("SpriteComponent: default width", 32, sc.width);
        assertEqual("SpriteComponent: default height", 32, sc.height);
        assertEqual("SpriteComponent: default sourceX", 0, sc.sourceX);
        assertEqual("SpriteComponent: default sourceY", 0, sc.sourceY);
        assertEqual("SpriteComponent: default sourceWidth", -1, sc.sourceWidth);
        assertEqual("SpriteComponent: default sourceHeight", -1, sc.sourceHeight);
        assertEqual("SpriteComponent: default pivotX", 0, sc.pivotX);
        assertEqual("SpriteComponent: default pivotY", 0, sc.pivotY);
        assertEqual("SpriteComponent: default scale", 1.0f, sc.scale);
        assertEqual("SpriteComponent: default rotation", 0f, sc.rotation);
        assertFalse("SpriteComponent: default flipX", sc.flipX);
        assertFalse("SpriteComponent: default flipY", sc.flipY);
        assertTrue("SpriteComponent: default visible", sc.visible);
    }

    // ==========================================
    // TilemapComponent Tests
    // ==========================================

    private void testTilemapComponent_Defaults() {
        TilemapComponent tc = new TilemapComponent();
        assertEqual("TilemapComponent: default tilemapFilePath", "", tc.tilemapFilePath);
        assertEqual("TilemapComponent: default scale", 1.0f, tc.scale);
        assertTrue("TilemapComponent: default visible", tc.visible);
        assertEqual("TilemapComponent: render order", -100, tc.getRenderOrder());
        assertEqual("TilemapComponent: execution order", 0, tc.getExecutionOrder());
    }

    private void testTilemapComponent_EmptyFile() {
        TilemapComponent tc = new TilemapComponent();
        // With empty file path, getTileWidth/Height should return 32 (default base)
        assertEqual("TilemapComponent: getTileWidth with no file", 32, tc.getTileWidth());
        assertEqual("TilemapComponent: getTileHeight with no file", 32, tc.getTileHeight());
        assertEqual("TilemapComponent: getMapWidth with no file", 0, tc.getMapWidth());
        assertEqual("TilemapComponent: getMapHeight with no file", 0, tc.getMapHeight());
    }

    /**
     * Movement asks for the collision grid twice per step for every moving
     * object; merging the layers each time made a new grid on every call.
     */
    private void testTilemapComponent_CollisionGridIsBuiltOncePerMap() {
        try {
            java.io.File file = java.io.File.createTempFile("layered", ".json");
            file.deleteOnExit();
            String json = "{\"tileWidth\":32,\"tileHeight\":32,\"mapWidth\":2,\"mapHeight\":2,\"layers\":["
                + "{\"name\":\"Floor\",\"tiles\":[[0,0],[0,0]],\"hasCollision\":false},"
                + "{\"name\":\"Walls\",\"tiles\":[[1,-1],[-1,-1]],\"hasCollision\":true}]}";
            java.nio.file.Files.write(file.toPath(), json.getBytes());
            TilemapComponent tc = new TilemapComponent();
            tc.loadTilemap(file.getPath());
            boolean[][] a = tc.getCollisionGrid();
            boolean[][] b = tc.getCollisionGrid();
            assertTrue("TilemapComponent: merged collision marks the wall tile", a[0][0] && !a[1][0] && !a[0][1]);
            assertTrue("TilemapComponent: the merged collision grid is reused, not rebuilt per call", a == b);
            json = json.replace("[[1,-1],[-1,-1]]", "[[-1,-1],[-1,1]]");
            java.nio.file.Files.write(file.toPath(), json.getBytes());
            tc.loadTilemap(file.getPath());
            boolean[][] c = tc.getCollisionGrid();
            assertTrue("TilemapComponent: loading a new map rebuilds the collision grid", !c[0][0] && c[1][1]);
        } catch (java.io.IOException e) {
            assertTrue("TilemapComponent: temp tilemap written (" + e.getMessage() + ")", false);
        }
    }

    /**
     * A 40x24 map of 8x8 tiles over two layers, using a 4-tile tileset written
     * to a temp folder. The wall layer leaves holes, so the floor shows through.
     */
    private java.io.File writeChunkTestMap() throws java.io.IOException {
        java.io.File dir = java.nio.file.Files.createTempDirectory("tiles").toFile();
        dir.deleteOnExit();
        BufferedImage set = new BufferedImage(32, 8, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = set.createGraphics();
        java.awt.Color[] colors = {java.awt.Color.DARK_GRAY, java.awt.Color.GRAY, new java.awt.Color(200, 60, 40), new java.awt.Color(40, 160, 220, 160)};
        for (int i = 0; i < 4; i++) {
            g.setColor(colors[i]);
            g.fillRect(i * 8, 0, 8, 8);
            g.setColor(java.awt.Color.BLACK);
            g.drawLine(i * 8, 0, i * 8 + 7, 7);
        }
        g.dispose();
        java.io.File png = new java.io.File(dir, "set.png");
        javax.imageio.ImageIO.write(set, "png", png);
        StringBuilder floor = new StringBuilder("["), walls = new StringBuilder("[");
        for (int c = 0; c < 40; c++) {
            floor.append(c > 0 ? "," : "").append('[');
            walls.append(c > 0 ? "," : "").append('[');
            for (int r = 0; r < 24; r++) {
                floor.append(r > 0 ? "," : "").append((c + r) % 2);
                walls.append(r > 0 ? "," : "").append((c * 7 + r * 3) % 5 == 0 ? 2 : (c + r) % 9 == 0 ? 3 : -1);
            }
            floor.append(']');
            walls.append(']');
        }
        floor.append(']');
        walls.append(']');
        String path = png.getAbsolutePath().replace("\\", "/");
        String json = "{\"tileWidth\":8,\"tileHeight\":8,\"mapWidth\":40,\"mapHeight\":24,\"layers\":["
            + "{\"name\":\"Floor\",\"tiles\":" + floor + ",\"tileSetTexturePath\":\"" + path + "\",\"tileSetColumns\":4,\"hasCollision\":false},"
            + "{\"name\":\"Walls\",\"tiles\":" + walls + ",\"tileSetTexturePath\":\"" + path + "\",\"tileSetColumns\":4,\"hasCollision\":true}]}";
        java.io.File map = new java.io.File(dir, "map.json");
        java.nio.file.Files.write(map.toPath(), json.getBytes());
        map.deleteOnExit();
        png.deleteOnExit();
        return map;
    }

    private BufferedImage drawTilemap(TilemapComponent tc) {
        BufferedImage img = new BufferedImage(320, 192, BufferedImage.TYPE_INT_ARGB);
        java.awt.Graphics2D g = img.createGraphics();
        try {
            tc.Render(g, new GameObject(0, 0, "Map"));
        } finally {
            g.dispose();
        }
        return img;
    }

    private void testTilemapComponent_StillMapIsDrawnFromPreparedChunks() {
        engine.Camera old = engine.Camera.getCurrent();
        engine.Camera.setCurrent(null);
        try {
            TilemapComponent tc = new TilemapComponent();
            tc.loadTilemap(writeChunkTestMap().getPath());
            drawTilemap(tc);
            int built = tc.getChunkBuilds();
            assertTrue("TilemapComponent: the first frame prepares the map's chunks (" + built + ")", built > 0);
            drawTilemap(tc);
            drawTilemap(tc);
            assertEqual("TilemapComponent: a still map reuses its prepared chunks", built, tc.getChunkBuilds());
        } catch (java.io.IOException e) {
            assertTrue("TilemapComponent: temp tilemap written (" + e.getMessage() + ")", false);
        } finally {
            engine.Camera.setCurrent(old);
        }
    }

    private void testTilemapComponent_ChunksLookLikeTiles() {
        engine.Camera old = engine.Camera.getCurrent();
        engine.Camera.setCurrent(null);
        try {
            java.io.File map = writeChunkTestMap();
            TilemapComponent chunked = new TilemapComponent();
            chunked.loadTilemap(map.getPath());
            TilemapComponent tiled = new TilemapComponent();
            tiled.cacheChunks = false;
            tiled.loadTilemap(map.getPath());
            BufferedImage a = drawTilemap(chunked), b = drawTilemap(tiled);
            int diff = 0;
            for (int y = 0; y < a.getHeight(); y++) {
                for (int x = 0; x < a.getWidth(); x++) {
                    if (a.getRGB(x, y) != b.getRGB(x, y)) diff++;
                }
            }
            int drawn = 0;
            for (int y = 0; y < b.getHeight(); y++) {
                for (int x = 0; x < b.getWidth(); x++) {
                    if ((b.getRGB(x, y) >>> 24) != 0) drawn++;
                }
            }
            assertTrue("TilemapComponent: the test map draws (" + drawn + " pixels)", drawn == 320 * 192);
            assertEqual("TilemapComponent: drawing from chunks looks exactly like drawing tile by tile", 0, diff);
        } catch (java.io.IOException e) {
            assertTrue("TilemapComponent: temp tilemap written (" + e.getMessage() + ")", false);
        } finally {
            engine.Camera.setCurrent(old);
        }
    }

    private void testTilemapComponent_ReloadRebuildsChunks() {
        engine.Camera old = engine.Camera.getCurrent();
        engine.Camera.setCurrent(null);
        try {
            java.io.File map = writeChunkTestMap();
            TilemapComponent tc = new TilemapComponent();
            tc.loadTilemap(map.getPath());
            drawTilemap(tc);
            int built = tc.getChunkBuilds();
            tc.loadTilemap(map.getPath());
            drawTilemap(tc);
            assertTrue("TilemapComponent: loading the map again prepares its chunks again", tc.getChunkBuilds() > built);
        } catch (java.io.IOException e) {
            assertTrue("TilemapComponent: temp tilemap written (" + e.getMessage() + ")", false);
        } finally {
            engine.Camera.setCurrent(old);
        }
    }

    private void testTilemapComponent_CoordinateConversions() {
        TilemapComponent tc = new TilemapComponent();
        // With no tilemap loaded, pixelToTileX/Y should return -1
        assertEqual("TilemapComponent: pixelToTileX with no file", -1, tc.pixelToTileX(50));
        assertEqual("TilemapComponent: pixelToTileY with no file", -1, tc.pixelToTileY(50));

        // tileToPixelX/Y should still return col * tileWidth / row * tileHeight
        assertEqual("TilemapComponent: tileToPixelX with no file", 32f, tc.tileToPixelX(1));
        assertEqual("TilemapComponent: tileToPixelY with no file", 64f, tc.tileToPixelY(2));
    }

    // ==========================================
    // UIButtonComponent Tests
    // ==========================================

    private void testUIButtonComponent_Defaults() {
        UIButtonComponent btn = new UIButtonComponent();
        assertEqual("UIButtonComponent: default text", "Click Me", btn.text);
        assertEqual("UIButtonComponent: default width", 120, btn.width);
        assertEqual("UIButtonComponent: default height", 40, btn.height);
        assertEqual("UIButtonComponent: default offsetX", 0, btn.offsetX);
        assertEqual("UIButtonComponent: default offsetY", 0, btn.offsetY);
        assertEqual("UIButtonComponent: default bgHexColor", "#444444", btn.bgHexColor);
        assertEqual("UIButtonComponent: default textHexColor", "#FFFFFF", btn.textHexColor);
        assertEqual("UIButtonComponent: default fontSize", 14, btn.fontSize);
        assertFalse("UIButtonComponent: default isHovered", btn.isHovered);
        assertFalse("UIButtonComponent: default isPressed", btn.isPressed);
    }

    // ==========================================
    // UIChatBoxComponent Tests
    // ==========================================

    private void testUIChatBoxComponent_Defaults() {
        UIChatBoxComponent chat = new UIChatBoxComponent();
        assertEqual("UIChatBoxComponent: default fullText", "Welcome to Rimach Engine! This text will automatically wrap and type out.", chat.fullText);
        assertEqual("UIChatBoxComponent: default width", 250, chat.width);
        assertEqual("UIChatBoxComponent: default height", 100, chat.height);
        assertEqual("UIChatBoxComponent: default offsetX", 0, chat.offsetX);
        assertEqual("UIChatBoxComponent: default offsetY", 0, chat.offsetY);
        assertEqual("UIChatBoxComponent: default padding", 15, chat.padding);
        assertEqual("UIChatBoxComponent: default bgHexColor", "#000080", chat.bgHexColor);
        assertEqual("UIChatBoxComponent: default textHexColor", "#FFFFFF", chat.textHexColor);
        assertEqual("UIChatBoxComponent: default fontSize", 14, chat.fontSize);
        assertEqual("UIChatBoxComponent: default currentText", "", chat.currentText);
    }

    // ==========================================
    // UIColliderComponent Tests
    // ==========================================

    private void testUIColliderComponent_Defaults() {
        UIColliderComponent col = new UIColliderComponent();
        assertEqual("UIColliderComponent: default width", 50, col.width);
        assertEqual("UIColliderComponent: default height", 50, col.height);
        assertEqual("UIColliderComponent: default offsetX", 0, col.offsetX);
        assertEqual("UIColliderComponent: default offsetY", 0, col.offsetY);
        assertTrue("UIColliderComponent: default showDebug", col.showDebug);
        assertEqual("UIColliderComponent: execution order", 0, col.getExecutionOrder());
    }

    private void testUIColliderComponent_BoundingBox() {
        UIColliderComponent col = new UIColliderComponent();
        col.width = 40;
        col.height = 30;
        col.offsetX = 5;
        col.offsetY = 10;

        GameObject obj = new GameObject(100, 200, "TestObj");
        BoundingBox box = col.getBoundingBox(obj);

        assertEqual("UIColliderComponent: bounding box x", 105f, box.x);
        assertEqual("UIColliderComponent: bounding box y", 210f, box.y);
        assertEqual("UIColliderComponent: bounding box width", 40f, box.width);
        assertEqual("UIColliderComponent: bounding box height", 30f, box.height);
    }

    private void testUIColliderComponent_BoundingBoxNullParent() {
        UIColliderComponent col = new UIColliderComponent();
        col.width = 60;
        col.height = 70;

        // null parent should still produce a valid box at (0,0)
        BoundingBox box = col.getBoundingBox(null);
        assertEqual("UIColliderComponent: bounding box with null parent x", 0f, box.x);
        assertEqual("UIColliderComponent: bounding box with null parent y", 0f, box.y);
        assertEqual("UIColliderComponent: bounding box with null parent width", 60f, box.width);
        assertEqual("UIColliderComponent: bounding box with null parent height", 70f, box.height);
    }

    // ==========================================
    // UILabelComponent Tests
    // ==========================================

    private void testUILabelComponent_Defaults() {
        UILabelComponent label = new UILabelComponent();
        assertEqual("UILabelComponent: default targetText", "Hello Engine!", label.targetText);
        assertEqual("UILabelComponent: default fontSize", 16, label.fontSize);
        assertEqual("UILabelComponent: default offsetX", 0, label.offsetX);
        assertEqual("UILabelComponent: default offsetY", 0, label.offsetY);
        assertEqual("UILabelComponent: default fontName", "Monospaced", label.fontName);
        assertEqual("UILabelComponent: default hexColor", "#FFFF00", label.hexColor);
        assertEqual("UILabelComponent: default text", "", label.text);
    }

    // ==========================================
    // UIShapeComponent Tests
    // ==========================================

    private void testUIShapeComponent_Defaults() {
        UIShapeComponent shape = new UIShapeComponent();
        assertEqual("UIShapeComponent: default width", 50, shape.width);
        assertEqual("UIShapeComponent: default height", 50, shape.height);
        assertEqual("UIShapeComponent: default offsetX", 0, shape.offsetX);
        assertEqual("UIShapeComponent: default offsetY", 0, shape.offsetY);
        assertEqual("UIShapeComponent: default hexColor", "#FF0000", shape.hexColor);
        assertFalse("UIShapeComponent: default isOval", shape.isOval);
    }

    // ==========================================
    // ParticleEffectComponent Tests
    // ==========================================

    private void testParticleEffectComponent_Defaults() {
        ParticleEffectComponent pec = new ParticleEffectComponent();
        assertFalse("ParticleEffectComponent: default emitOnUpdate", pec.emitOnUpdate);
        assertEqual("ParticleEffectComponent: default particlesPerSecond", 20f, pec.particlesPerSecond);
        assertEqual("ParticleEffectComponent: default burstCount", 5, pec.burstCount);
        assertEqual("ParticleEffectComponent: default lifetimeMin", 0.5f, pec.lifetimeMin);
        assertEqual("ParticleEffectComponent: default lifetimeMax", 1.5f, pec.lifetimeMax);
        assertEqual("ParticleEffectComponent: default speedMin", 20f, pec.speedMin);
        assertEqual("ParticleEffectComponent: default speedMax", 80f, pec.speedMax);
        assertEqual("ParticleEffectComponent: default gravity", 0f, pec.gravity);
        assertEqual("ParticleEffectComponent: default startSize", 4f, pec.startSize);
        assertEqual("ParticleEffectComponent: default endSize", 1f, pec.endSize);
        assertTrue("ParticleEffectComponent: default fadeOut", pec.fadeOut);
        assertEqual("ParticleEffectComponent: execution order", -20, pec.getExecutionOrder());
        assertEqual("ParticleEffectComponent: render order", 0, pec.getRenderOrder());
    }

    private void testParticleEffectComponent_BuildConfig() {
        ParticleEmitter.clear();
        ParticleEffectComponent pec = new ParticleEffectComponent();
        pec.lifetimeMin = 0.2f;
        pec.lifetimeMax = 0.5f;
        pec.speedMin = 10;
        pec.speedMax = 30;
        pec.gravity = 50f;
        pec.startSize = 6f;
        pec.endSize = 2f;
        pec.fadeOut = false;

        // Emit via component — triggers buildConfig internally
        pec.burstCount = 3;
        pec.emitBurst(0f, 0f);
        assertEqual("ParticleEffectComponent: emitBurst produces particles", 3, ParticleEmitter.getParticleCount());

        // Clean up
        ParticleEmitter.clear();
    }

    private void testParticleEffectComponent_EmitBurst() {
        ParticleEmitter.clear();
        ParticleEffectComponent pec = new ParticleEffectComponent();
        pec.burstCount = 7;
        pec.lifetimeMin = 1f;
        pec.lifetimeMax = 1f;
        pec.speedMin = 0;
        pec.speedMax = 0;

        pec.emitBurst(0f, 0f);
        assertEqual("ParticleEffectComponent: emitBurst count", 7, ParticleEmitter.getParticleCount());

        ParticleEmitter.clear();
    }

    private void testParticleEffectComponent_EmitDirectional() {
        ParticleEmitter.clear();
        ParticleEffectComponent pec = new ParticleEffectComponent();
        pec.burstCount = 4;
        pec.lifetimeMin = 1f;
        pec.lifetimeMax = 1f;
        pec.speedMin = 50;
        pec.speedMax = 50;

        // Emit rightward (angle=0)
        pec.emitDirectional(0f, 0f, 0f, 0.1f);
        assertEqual("ParticleEffectComponent: emitDirectional count", 4, ParticleEmitter.getParticleCount());

        // Update one frame — particles should still be alive
        ParticleEmitter.update(0.016f);
        assertEqual("ParticleEffectComponent: directional particles alive", 4, ParticleEmitter.getParticleCount());

        ParticleEmitter.clear();
    }

    // ==========================================
    // ASSERTION HELPERS
    // ==========================================

    private void assertTrue(String label, boolean condition) {
        if (condition) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected true)");
            failed++;
        }
    }

    private void assertFalse(String label, boolean condition) {
        if (!condition) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected false)");
            failed++;
        }
    }

    private void assertEqual(String label, int expected, int actual) {
        if (expected == actual) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")");
            failed++;
        }
    }

    private void assertEqual(String label, float expected, float actual) {
        if (Math.abs(expected - actual) < 0.001f) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected " + expected + ", got " + actual + ")");
            failed++;
        }
    }

    private void assertEqual(String label, String expected, String actual) {
        if (expected == null ? actual == null : expected.equals(actual)) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected \"" + expected + "\", got \"" + actual + "\")");
            failed++;
        }
    }

    private void assertNotNull(String label, Object obj) {
        if (obj != null) {
            results.add("  PASS: " + label);
            passed++;
        } else {
            results.add("  FAIL: " + label + " (expected non-null)");
            failed++;
        }
    }
}