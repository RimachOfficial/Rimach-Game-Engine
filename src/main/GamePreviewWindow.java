package main;

import java.awt.Color;
import java.awt.Dimension;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;

import javax.swing.JFrame;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

import engine.Camera;
import engine.GameLoop;
import engine.GameLoopRunner;
import engine.GameObject;
import engine.InputManager;
import engine.LightSystem;
import engine.SceneRenderer;

/**
 * A separate game preview window that opens maximized.
 * Runs its own game loop via {@link GameLoop}, independent of the
 * main editor's GamePreview tab.
 */
@SuppressWarnings("this-escape")
public class GamePreviewWindow extends JFrame {
    private static final long serialVersionUID = 1L;
    
    private final GameCanvas canvas;
    private final transient InputManager inputManager = new InputManager();
    
    private final transient Camera camera = new Camera(800, 600); // updated on each paint
    
    /** The shared fixed-timestep game loop. */
    private transient GameLoop gameLoop;
    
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
    
    private void startGame() {
        if (gameLoop != null && gameLoop.isRunning()) return;

        // Reset the shared FPS tracker (owned by GamePanel)
        GamePanel gp = Main.getGamePanel();
        if (gp != null) {
            gp.getFpsTracker().reset();
        }

        gameLoop = GameLoopRunner.start(
            camera,
            Main.getCollisionSystem(),
            Main.activeScene,
            inputManager,
            canvas::repaint,
            null, // FPS is now tracked via paintComponent, not the game loop
            () -> {
                if (Main.editorPanel != null) {
                    Main.editorPanel.markDirty();
                }
            }
        );
    }
    
    private void stopGame() {
        GamePanel gp = Main.getGamePanel();
        if (gp != null) {
            gp.getFpsTracker().reset();
        }

        GameLoopRunner.stop(gameLoop, () -> {
            gameLoop = null;

            // Restore GamePanel's Camera and InputManager as the active instances
            if (gp != null) {
                Camera.setCurrent(gp.getCamera());
                InputManager.setCurrent(gp.getInputManager());
            }
        });
    }
    
    /**
     * The rendering panel within the game preview window.
     */
    private class GameCanvas extends JPanel {
        private static final long serialVersionUID = 1L;
        
        private final transient java.util.ArrayList<GameObject> flatList = new java.util.ArrayList<>();
        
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
            
            SceneRenderer.renderScene(g2, camera, Main.activeScene, flatList, true);

            // -- Darkness overlay with dynamic lights --
            LightSystem.clearLights();
            for (GameObject obj : Main.activeScene.getAllGameObjectsFlat()) {
                components.LightComponent lc = obj.GetComponent(components.LightComponent.class);
                if (lc != null && obj.isActive()) {
                    LightSystem.registerLight(lc);
                }
            }
            LightSystem.render(g2, getWidth(), getHeight(), camera);

            // Record this completed frame for real FPS tracking
            GamePanel gp = Main.getGamePanel();
            if (gp != null) {
                gp.getFpsTracker().recordFrame();
            }
        }
        
    }
}