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

import engine.GameObject;
import engine.InputManager;
import engine.ScreenShake;
import engine.TimerManager;

/**
 * A separate game preview window that opens maximized.
 * Runs its own game loop independent of the main editor's GamePreview tab.
 */
public class GamePreviewWindow extends JFrame {
    
    private final GameCanvas canvas;
    private volatile boolean isRunning = false;
    private Thread gameThread;
    private final InputManager inputManager = new InputManager();
    
    // FPS tracking
    private int frames;
    private long fpsTimer;
    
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
            // Request focus for keyboard input
            canvas.requestFocusInWindow();
        });
        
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
        if (isRunning) return;
        isRunning = true;
        gameThread = new Thread(this::gameLoop);
        gameThread.start();
    }
    
    private void stopGame() {
        isRunning = false;
        TimerManager.cancelAll();
    }
    
    private void gameLoop() {
        long lastTime = System.nanoTime();
        double ns = 1000000000.0 / 60.0;
        double delta = 0;
        
        // FPS tracking
        frames = 0;
        fpsTimer = System.currentTimeMillis();
        
        while (isRunning) {
            long now = System.nanoTime();
            delta += (now - lastTime) / ns;
            lastTime = now;
            
            float deltaSec = (float) (ns / 1000000000.0);
            
            boolean shouldRender = false;
            while (delta >= 1) {
                updateScene();
                TimerManager.update(deltaSec);
                ScreenShake.update(deltaSec);
                delta--;
                shouldRender = true;
            }
            
            if (shouldRender) {
                SwingUtilities.invokeLater(canvas::repaint);
                frames++;
            }
            
            // FPS counter — update the editor toolbar label once per second
            if (System.currentTimeMillis() - fpsTimer > 1000) {
                fpsTimer += 1000;
                final int fps = frames;
                SwingUtilities.invokeLater(() -> updateEditorFps(fps));
                frames = 0;
            }
            
            // Signal the editor's 2FPS idle timer that cached data is stale
            if (shouldRender && Main.editorPanel != null) {
                Main.editorPanel.markDirty();
            }
            
            try {
                Thread.sleep(2);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
        }
        
        // Reset FPS to 0 when stopped
        SwingUtilities.invokeLater(() -> updateEditorFps(0));
    }
    
    private void updateScene() {
        InputManager.setCurrent(inputManager);
        
        if (Main.activeScene != null && Main.activeScene.GetGameObjects() != null) {
            // Flatten hierarchy so child objects' scripts also run
            java.util.ArrayList<GameObject> allObjects = new java.util.ArrayList<>();
            flattenForUpdate(Main.activeScene.GetGameObjects(), allObjects);
            for (GameObject obj : allObjects) {
                obj.UpdateEachScriptTheGameObjectHas();
            }
        }
    }
    
    private void flattenForUpdate(java.util.List<GameObject> source, java.util.List<GameObject> out) {
        if (source == null) return;
        for (GameObject obj : source) {
            out.add(obj);
            flattenForUpdate(obj.getChildren(), out);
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
            
            // Apply screen shake offset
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