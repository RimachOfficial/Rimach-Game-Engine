package engine;

import java.awt.Graphics2D;

public interface ScriptObject {
    void Update(GameObject parent);
    
    default void Render(Graphics2D g2, GameObject parent) {}
}