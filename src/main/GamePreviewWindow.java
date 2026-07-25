package main;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.Toolkit;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.util.Comparator;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import engine.Camera;
import engine.GameLoop;
import engine.GameObject;
import engine.InputManager;
import engine.ParticleEmitter;
import engine.ScreenShake;
import engine.TimerManager;

/**
 * A separate game preview window that opens maximized.
 * Runs its own game loop via {@link GameLoop}, independent of the
 * main editor's GamePreview tab.
 */
public class GamePreviewWindow extends JFrame {
    
    private final GameCanvas canvas;
    private final InputManager inputManager = new InputManager();
    
    private final Camera camera = new Camera(800, 600); // updated on each paint
    
    /** The shared fixed-timestep game loop. */
    private GameLoop gameLoop;
    
    public GamePreviewWindow() {
        setTitle("Game Preview (Maximized)");
        setDefaultCloseOperation(JFrame.DISPOSE_ON_CLOSE);
        setResizable(true);
        
        // Start maximized
        setExtendedState(JFrame.MAXIMIZED_BOTH);
        
        canvas = new GameCanvas();
        add(canvas);
        
        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                // Notify GamePanel to reset UI state when the window is manually closed
                GamePanel gp = Main.getGamePanel();
                if (gp != null) {
                    gp.onGamePreviewWindowClosing();
                }
            }
            
            @Override
            public void windowClosed(WindowEvent e) {
                stopGame();
            }
        });
        
        pack();
        setLocationRelativeTo(null);
        setVisible(true);
        
        // Ensure maximized state is applied after pack + show
        SwingUtilities.invokeLater(() -> {
            setExtendedState(JFrame.MAXIMIZED_BOTH);
            canvas.requestFocusInWindow();
        });
        
        // Register this window's Camera as the active one for component access
        Camera.setCurrent(camera);
        
        startGame();
    }
    
    /** Updates the FPS label in the main editor toolbar. */
    private void updateEditorFps(int fps) {
        GamePanel gp = Main.getGamePanel();
        if (gp != null) {
            gp.updateFpsLabel(fps);
        }
    }
    
    private void startGame() {
        if (gameLoop != null && gameLoop.isRunning()) return;
        
        // Start the background particle simulation thread
        engine.ParticleEmitter.startBackgroundThread();
        
        gameLoop = new GameLoop(deltaSec -> {
            camera.update(deltaSec);
            updateScene();
            TimerManager.update(deltaSec);
            ScreenShake.update(deltaSec);
        });
        
        // Capture local copy so the lambda doesn't NPE if stopGame() nulls the field
        final GameLoop capturedLoop = gameLoop;
        capturedLoop.start(() -> {
            SwingUtilities.invokeLater(canvas::repaint);
            // Push FPS to editor toolbar
            final int fps = capturedLoop.getFps();
            SwingUtilities.invokeLater(() -> updateEditorFps(fps));
            // Signal the editor's 2FPS idle timer that cached data is stale
            if (Main.editorPanel != null) {
                Main.editorPanel.markDirty();
            }
        });
    }
    
    private void stopGame() {
        if (gameLoop != null) {
            gameLoop.stop();
            gameLoop = null;
        }
        ParticleEmitter.clear();
        SwingUtilities.invokeLater(() -> updateEditorFps(0));
        
        // Restore GamePanel's Camera and InputManager as the active instances
        GamePanel gp = Main.getGamePanel();
        if (gp != null) {
            Camera.setCurrent(gp.getCamera());
            InputManager.setCurrent(gp.getInputManager());
        }
    }
    
    private void updateScene() {
        InputManager.setCurrent(inputManager);
        
        if (Main.activeScene != null && Main.activeScene.GetGameObjects() != null) {
            // 1. Ensure the tilemap is registered with the collision system
            engine.CollisionSystem cs = main.Main.getCollisionSystem();
            if (cs != null) {
                cs.clear();

                // Auto-find and register a TilemapComponent if one exists and isn't registered
                if (cs.getTilemap() == null) {
                    for (GameObject obj : main.Main.activeScene.getAllGameObjectsFlat()) {
                        components.TilemapComponent tm = obj.GetComponent(components.TilemapComponent.class);
                        if (tm != null) {
                            cs.setTilemap(tm);
                            break;
                        }
                    }
                }
            }

            // 2. Per-phase sweeps across ALL objects (global phase ordering)
            //    Phase order: EarlyUpdate → Update → FixedUpdate → LateUpdate
            //    This guarantees colliders are registered (EarlyUpdate) BEFORE
            //    any overlap queries run (Update/FixedUpdate).

            // Phase 1: EarlyUpdate — register colliders, input polling
            for (GameObject obj : Main.activeScene.GetGameObjects()) {
                obj.runPhaseEarlyUpdate();
            }

            // Phase 2: Update — gameplay logic, overlap detection
            for (GameObject obj : Main.activeScene.GetGameObjects()) {
                obj.runPhaseUpdate();
            }

            // Phase 3: FixedUpdate — physics, moveAndCollide
            for (GameObject obj : Main.activeScene.GetGameObjects()) {
                obj.runPhaseFixedUpdate();
            }

            // Phase 4: LateUpdate — camera follow, UI positioning
            for (GameObject obj : Main.activeScene.GetGameObjects()) {
                obj.runPhaseLateUpdate();
            }
        }
    }
    
    /**
     * The rendering panel within the game preview window.
     */
    private class GameCanvas extends JPanel {
        
        private final java.util.ArrayList<GameObject> flatList = new java.util.ArrayList<>();
        
        GameCanvas() {
            setBackground(Color.BLACK);
            setFocusable(true);
            addKeyListener(inputManager);
            addMouseListener(inputManager);
            addMouseMotionListener(inputManager);
            setPreferredSize(new Dimension(800, 600));
        }
        
        @Override
        protected void paintComponent(java.awt.Graphics g) {
            super.paintComponent(g);
            if (Main.activeScene == null || Main.activeScene.GetGameObjects() == null) return;
            
            java.awt.Graphics2D g2 = (java.awt.Graphics2D) g;
            
            // Update viewport size to match current canvas size (handles resize)
            camera.setViewportSize(getWidth(), getHeight());
            
            // Apply camera transform FIRST, then screen shake in camera space
            camera.applyTransform(g2);
            g2.translate(ScreenShake.getOffsetX(), ScreenShake.getOffsetY());
            
            flatList.clear();
            flattenHierarchy(Main.activeScene.GetGameObjects(), flatList);
            flatList.sort(Comparator.comparingInt(GameObject::getRenderLayer));
            
            for (GameObject obj : flatList) {
                if (obj.getGameObjectScripts() != null) {
                    for (engine.ScriptObject script : obj.getGameObjectScripts()) {
                        script.Render(g2, obj);
                    }
                }
            }

            // Render particles in world space (camera transform still active)
            ParticleEmitter.render(g2);

            // Undo screen shake first, then restore camera transform
            g2.translate(-ScreenShake.getOffsetX(), -ScreenShake.getOffsetY());
            camera.restoreTransform(g2);
            
            Toolkit.getDefaultToolkit().sync();
        }
        
        private void flattenHierarchy(java.util.List<GameObject> sourceList, java.util.List<GameObject> result) {
            if (sourceList == null) return;
            for (GameObject obj : sourceList) {
                result.add(obj);
                flattenHierarchy(obj.getChildren(), result);
            }
        }
    }
}