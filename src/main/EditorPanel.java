package main;

import engine.Camera;
import engine.GameObject;
import engine.ScreenShake;
import engine.commands.CommandManager;
import engine.commands.MoveObjectCommand;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Cursor;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.Point;
import java.awt.Rectangle;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.AffineTransform;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

@SuppressWarnings("this-escape")
public class EditorPanel extends JPanel {
    private static final long serialVersionUID = 1L;

    // ---- Grid and gizmo constants scaled by globalScale ----
    private static final int BASE_GRID_SPACING = 40;
    private static final int BASE_GIZMO_SIZE = 44;     // selection box width/height
    private static final int BASE_GIZMO_HALF = 22;     // half of gizmo size
    private static final int BASE_ARROW_LENGTH = 40;   // length of arrows from center
    private static final int BASE_ARROW_TIP = 12;      // arrowhead tip distance
    private static final int BASE_ARROW_HEAD = 6;      // arrowhead half-width
    private static final int BASE_HITBOX_WIDTH = 20;   // width of drag hitboxes
    private static final int BASE_HITBOX_HEIGHT = 20;  // height of drag hitboxes
    private static final int BASE_OBJECT_SIZE = 40;    // fill rect for objects in editor

    private int gridSpacing()    { return SettingsManager.getScaledSize(BASE_GRID_SPACING); }
    private int gizmoSize()      { return SettingsManager.getScaledSize(BASE_GIZMO_SIZE); }
    private int gizmoHalf()      { return SettingsManager.getScaledSize(BASE_GIZMO_HALF); }
    private int arrowLength()    { return SettingsManager.getScaledSize(BASE_ARROW_LENGTH); }
    private int arrowTip()       { return SettingsManager.getScaledSize(BASE_ARROW_TIP); }
    private int arrowHead()      { return SettingsManager.getScaledSize(BASE_ARROW_HEAD); }
    private int hitboxWidth()    { return SettingsManager.getScaledSize(BASE_HITBOX_WIDTH); }
    private int hitboxHeight()   { return SettingsManager.getScaledSize(BASE_HITBOX_HEIGHT); }
    private int objectSize()     { return SettingsManager.getScaledSize(BASE_OBJECT_SIZE); }

    /** Idle timer that repaints at ~2 FPS when no user interaction is happening. */
    private Timer idleTimer;
    
    /** Tracks whether the user is currently interacting (panning, dragging, zooming). */
    @SuppressWarnings("unused")
    private boolean isInteracting = false;

    private double cameraX = 0;
    private double cameraY = 0;
    private double zoomFactor = 1.0;
    
    private boolean isPanning = false;
    private int lastPanX, lastPanY;

    private boolean draggingX = false;
    private boolean draggingY = false;
    private boolean draggingFree = false;
    private int dragStartX, dragStartY;
    private int originalObjX, originalObjY;
    
    /** Tracks the selected object at the start of a drag for undo/redo. */
    private transient GameObject dragStartObj = null;
    
    private Rectangle xArrowHitbox = new Rectangle();
    private Rectangle yArrowHitbox = new Rectangle();
    private Rectangle freeMoveHitbox = new Rectangle();

    private final java.util.ArrayList<GameObject> flatList = new java.util.ArrayList<>();
    private boolean needsSort = true; // Dirty flag: only rebuild/sort when true
    
    public EditorPanel() {
        this.setBackground(new Color(40, 44, 52)); 
        this.setDoubleBuffered(true);

        setupMouseListeners();
        
        // Idle timer: repaints at 2 FPS (500ms) when no interaction is happening.
        // This ensures things like script-driven position changes or external updates
        // are reflected in the editor without a full 60 FPS loop.
        idleTimer = new Timer(500, e -> repaint());
        idleTimer.setRepeats(true);
        idleTimer.start();
    }
    
    /**
     * Marks the flat list as needing a rebuild and sort.
     * Call this when the scene hierarchy or render layers change.
     */
    public void markDirty() {
        needsSort = true;
    }
    
    /**
     * Pauses the idle timer during active user interaction (pan, drag, zoom).
     * Resumes it after the interaction ends.
     */
    private void setInteracting(boolean interacting) {
        isInteracting = interacting;
        if (interacting) {
            idleTimer.stop();
        } else {
            idleTimer.start();
        }
    }

    private Point screenToWorld(Point p) {
        int worldX = (int) ((p.x - cameraX) / zoomFactor);
        int worldY = (int) ((p.y - cameraY) / zoomFactor);
        return new Point(worldX, worldY);
    }

    private void setupMouseListeners() {
        MouseAdapter mouseHandler = new MouseAdapter() {
            
            @Override
            public void mousePressed(MouseEvent e) {
                
                if (SwingUtilities.isMiddleMouseButton(e)) {
                    isPanning = true;
                    lastPanX = e.getX();
                    lastPanY = e.getY();
                    setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                    setInteracting(true);
                    return;
                }

               
                if (SwingUtilities.isLeftMouseButton(e)) {
                    if (Main.activeScene == null) return;
                    GameObject selected = Main.activeScene.getSelectedObject();
                    if (selected == null) return;

                    
                    Point worldPoint = screenToWorld(e.getPoint());

                    if (xArrowHitbox.contains(worldPoint)) {
                        draggingX = true;
                        storeInitialDragState(e, selected);
                        dragStartObj = selected;
                        setInteracting(true);
                    } else if (yArrowHitbox.contains(worldPoint)) {
                        draggingY = true;
                        storeInitialDragState(e, selected);
                        dragStartObj = selected;
                        setInteracting(true);
                    } else if (freeMoveHitbox.contains(worldPoint)) {
                        draggingFree = true;
                        storeInitialDragState(e, selected);
                        dragStartObj = selected;
                        setInteracting(true);
                    }
                }
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (SwingUtilities.isMiddleMouseButton(e)) {
                    isPanning = false;
                }
                
                // If we were dragging, check if the position changed and create a command
                if ((draggingX || draggingY || draggingFree) && dragStartObj != null) {
                    int currentX = dragStartObj.getGameObject_XPos();
                    int currentY = dragStartObj.getGameObject_YPos();
                    if (currentX != originalObjX || currentY != originalObjY) {
                        CommandManager.getInstance().executeCommand(
                            new MoveObjectCommand(dragStartObj, originalObjX, originalObjY, currentX, currentY));
                        // Mark scene as dirty after command execution (for undo/redo tracking)
                        if (Main.activeScene != null) {
                            Main.activeScene.markDirty();
                        }
                    }
                }
                
                draggingX = false;
                draggingY = false;
                draggingFree = false;
                dragStartObj = null;
                setCursor(Cursor.getPredefinedCursor(Cursor.DEFAULT_CURSOR));
                setInteracting(false);
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                
                if (isPanning) {
                    cameraX += (e.getX() - lastPanX);
                    cameraY += (e.getY() - lastPanY);
                    lastPanX = e.getX();
                    lastPanY = e.getY();
                    repaint();
                    return;
                }

                
                if (Main.activeScene == null) return;
                GameObject selected = Main.activeScene.getSelectedObject();
                if (selected == null) return;

                
                int deltaX = (int) ((e.getX() - dragStartX) / zoomFactor);
                int deltaY = (int) ((e.getY() - dragStartY) / zoomFactor);

                // Calculate the delta that will be applied
                int moveDx = 0, moveDy = 0;
                if (draggingFree) {
                    moveDx = originalObjX + deltaX - selected.getGameObject_XPos();
                    moveDy = originalObjY + deltaY - selected.getGameObject_YPos();
                    selected.setGameObject_XPos(originalObjX + deltaX);
                    selected.setGameObject_YPos(originalObjY + deltaY);
                    setCursor(Cursor.getPredefinedCursor(Cursor.MOVE_CURSOR));
                } else if (draggingX) {
                    moveDx = originalObjX + deltaX - selected.getGameObject_XPos();
                    selected.setGameObject_XPos(originalObjX + deltaX);
                    setCursor(Cursor.getPredefinedCursor(Cursor.E_RESIZE_CURSOR));
                } else if (draggingY) {
                    moveDy = originalObjY + deltaY - selected.getGameObject_YPos();
                    selected.setGameObject_YPos(originalObjY + deltaY);
                    setCursor(Cursor.getPredefinedCursor(Cursor.N_RESIZE_CURSOR));
                }

                // Recursively move children by the same delta so they follow in the editor
                if (draggingX || draggingY || draggingFree) {
                    if (selected.getChildren() != null && (moveDx != 0 || moveDy != 0)) {
                        moveChildrenBy(selected, moveDx, moveDy);
                    }
                    // Mark scene as dirty since object position changed
                    if (Main.activeScene != null) {
                        Main.activeScene.markDirty();
                    }
                    Main.pwp.showObject(selected);
                    repaint();
                }
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                if (isPanning) return;
                
                Point worldPoint = screenToWorld(e.getPoint());
                
                if (xArrowHitbox.contains(worldPoint) || yArrowHitbox.contains(worldPoint) || freeMoveHitbox.contains(worldPoint)) {
                    setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
                } else {
                    setCursor(Cursor.getPredefinedCursor(Cursor.DEFAULT_CURSOR));
                }
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                double zoomSensitivity = 0.1;
                double oldZoom = zoomFactor;

                // Scroll Up = Zoom In, Scroll Down = Zoom Out
                if (e.getWheelRotation() < 0) {
                    zoomFactor += zoomSensitivity;
                } else {
                    zoomFactor -= zoomSensitivity;
                }

                
                zoomFactor = Math.max(0.2, Math.min(zoomFactor, 5.0));

                
                double zoomMultiplier = zoomFactor / oldZoom;
                cameraX = e.getX() - (e.getX() - cameraX) * zoomMultiplier;
                cameraY = e.getY() - (e.getY() - cameraY) * zoomMultiplier;
                
                setInteracting(true);
                repaint();
                // Restart idle timer after zoom finishes (mouse wheel is discrete events)
                Timer restartTimer = new Timer(1000, ev -> setInteracting(false));
                restartTimer.setRepeats(false);
                restartTimer.start();
            }
        };

        this.addMouseListener(mouseHandler);
        this.addMouseMotionListener(mouseHandler);
        this.addMouseWheelListener(mouseHandler); 
    }

    private void storeInitialDragState(MouseEvent e, GameObject selected) {
        dragStartX = e.getX();
        dragStartY = e.getY();
        originalObjX = selected.getGameObject_XPos();
        originalObjY = selected.getGameObject_YPos();
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g); 

        if (Main.activeScene == null) return;

        Graphics2D g2 = (Graphics2D) g;
        
        
        AffineTransform originalTransform = g2.getTransform();

        // --- APPLY CAMERA TRANSFORMATIONS ---
        g2.translate(cameraX + ScreenShake.getOffsetX(), cameraY + ScreenShake.getOffsetY());
        g2.scale(zoomFactor, zoomFactor);

        // --- 1. Draw Infinite Background Grid (spacing scaled by globalScale) ---
        int spacing = gridSpacing();
        
        int startX = (int) (-cameraX / zoomFactor);
        int startY = (int) (-cameraY / zoomFactor);
        int endX = startX + (int) (getWidth() / zoomFactor);
        int endY = startY + (int) (getHeight() / zoomFactor);

        
        startX = (startX / spacing) * spacing - spacing;
        startY = (startY / spacing) * spacing - spacing;

        g2.setColor(new Color(50, 55, 65));
        for (int i = startX; i <= endX + spacing; i += spacing) {
            g2.drawLine(i, startY, i, endY + spacing);
        }
        for (int i = startY; i <= endY + spacing; i += spacing) {
            g2.drawLine(startX, i, endX + spacing, i);
        }

        // --- 2. Draw ALL GameObjects ---
        // Save and clear the engine Camera so TilemapComponent (which uses
        // Camera.getCurrent() for culling) renders all tiles. The editor has
        // its own independent pan/zoom camera; the engine Camera is only
        // valid during gameplay. We restore it afterwards so GamePanel /
        // StandalonePlayer and maximized window are unaffected.
        Camera prevCam = Camera.getCurrent();
        Camera.setCurrent(null);
        try {
        if (Main.activeScene.GetGameObjects() != null) {
            // Check if any GameObject has a dirty render layer
            boolean anyDirty = needsSort;
            if (!anyDirty) {
                for (GameObject obj : main.Main.activeScene.GetGameObjects()) {
                    if (isAnyRenderLayerDirty(obj)) {
                        anyDirty = true;
                        break;
                    }
                }
            }
            
            // Only rebuild and sort if the dirty flag is set
            if (anyDirty) {
                flatList.clear(); 
                flattenHierarchy(main.Main.activeScene.GetGameObjects(), flatList);
                flatList.sort(java.util.Comparator.comparingInt(GameObject::getRenderLayer));
                needsSort = false;
                
                // Clear dirty flags after sorting
                clearAllRenderLayerDirty(main.Main.activeScene.GetGameObjects());
            }

            int objSize = objectSize();
            for (GameObject obj : flatList) {
                int ox = obj.getGameObject_XPos();
                int oy = obj.getGameObject_YPos();
                
                g2.setColor(new Color(100, 150, 240));
                g2.fillRect(ox - (objSize / 2), oy - (objSize / 2), objSize, objSize);
                g2.setColor(Color.WHITE);
                g2.drawString(obj.Get_GameObjectName(), ox - (objSize / 2), oy - (objSize / 2) - 5);
                
                obj.RenderEachScriptTheGameObjectHas(g2);
            }
        }

        // --- 3. Draw Selected Object & Gizmos (sizes scaled by globalScale) ---
        GameObject selected = Main.activeScene.getSelectedObject();
        if (selected != null) {
            g2.setStroke(new BasicStroke(2));

            int ox = selected.getGameObject_XPos();
            int oy = selected.getGameObject_YPos();
            
            int gHalf = gizmoHalf();
            int gSize = gizmoSize();
            g2.setColor(Color.YELLOW);
            g2.drawRect(ox - gHalf, oy - gHalf, gSize, gSize);

            // Hitbox bounds use scaled sizes
            int hw = hitboxWidth();
            int hh = hitboxHeight();
            int aLen = arrowLength();
            int aTip = arrowTip();
            int aHead = arrowHead();
            int hwHalf = hw / 2;
            int hhHalf = hh / 2;

            yArrowHitbox.setBounds(ox - hwHalf, oy - aLen - hhHalf, hw, aLen);
            xArrowHitbox.setBounds(ox + hhHalf, oy - hwHalf, aLen, hw);
            freeMoveHitbox.setBounds(ox - hwHalf, oy - hhHalf, hw, hh);
            
            // Green Y-axis arrow
            g2.setColor(Color.GREEN);
            g2.drawLine(ox, oy - hhHalf, ox, oy - aLen);
            g2.fillPolygon(new int[]{ox - aHead, ox, ox + aHead}, new int[]{oy - aLen, oy - aLen - aTip, oy - aLen}, 3);
            
            // Red X-axis arrow
            g2.setColor(Color.RED);
            g2.drawLine(ox + hhHalf, oy, ox + aLen, oy);
            g2.fillPolygon(new int[]{ox + aLen, ox + aLen + aTip, ox + aLen}, new int[]{oy - aHead, oy, oy + aHead}, 3);
            
            // Draw free-move box at base of arrows (center of object)
            g2.setColor(Color.WHITE);
            g2.fillRect(ox - hwHalf, oy - hhHalf, hw, hh);
            g2.setColor(Color.BLACK);
            g2.drawRect(ox - hwHalf, oy - hhHalf, hw, hh);
        } else {
            xArrowHitbox.setBounds(0, 0, 0, 0);
            yArrowHitbox.setBounds(0, 0, 0, 0);
            freeMoveHitbox.setBounds(0, 0, 0, 0);
        }
        
        } finally {
            Camera.setCurrent(prevCam);
        }
        
        g2.setTransform(originalTransform);
    }

    /**
     * Recursively moves all children of the given GameObject by the specified delta.
     * Used so that when a parent object is dragged in the editor, its children move with it.
     */
    private void moveChildrenBy(GameObject parent, int dx, int dy) {
        if (parent.getChildren() == null) return;
        for (GameObject child : parent.getChildren()) {
            child.setGameObject_XPos(child.getGameObject_XPos() + dx);
            child.setGameObject_YPos(child.getGameObject_YPos() + dy);
            moveChildrenBy(child, dx, dy);
        }
    }

    /**
     * Recursively checks if any GameObject in the hierarchy has a dirty render layer.
     */
    private boolean isAnyRenderLayerDirty(GameObject obj) {
        if (obj.isRenderLayerDirty()) return true;
        for (GameObject child : obj.getChildren()) {
            if (isAnyRenderLayerDirty(child)) return true;
        }
        return false;
    }
    
    /**
     * Recursively clears the dirty flag on all GameObjects in the hierarchy.
     */
    private void clearAllRenderLayerDirty(java.util.List<GameObject> list) {
        for (GameObject obj : list) {
            obj.clearRenderLayerDirty();
            clearAllRenderLayerDirty(obj.getChildren());
        }
    }
    
    private void flattenHierarchy(java.util.List<GameObject> sourceList, java.util.List<GameObject> flatList) {
        if (sourceList == null) return;
        for (GameObject obj : sourceList) {
            flatList.add(obj);
            flattenHierarchy(obj.getChildren(), flatList);
        }
    }
    
}