package testScripts;

import java.awt.Graphics2D;

import engine.GameObject;
import engine.PlayStartListener;
import engine.Scene;
import engine.ScriptObject;

/** A script saved into test scenes that notes the last scene it was told started playing. */
public class PlayStartProbe implements ScriptObject, PlayStartListener {

    static volatile Scene startedScene;

    @Override
    public void onPlayStarted(Scene scene) {
        startedScene = scene;
    }

    @Override public void Update(GameObject parent) {}
    @Override public void Render(Graphics2D g2, GameObject parent) {}
}
