package main.inspector;

import components.AnimationComponent;
import components.SpriteComponent;
import engine.GameObject;
import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.FlowLayout;
import java.lang.reflect.Field;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.JLabel;
import javax.swing.JPanel;
import main.Main;

/**
 * Builds the animation playback controls for the inspector panel.
 * <p>
 * Extracted from {@link main.PropertiesWindowPanel#buildDynamicInspector()} to reduce
 * the size of that monolithic method. This class handles clip selection,
 * play/stop buttons, and frame-snapping to SpriteComponent.
 * </p>
 */
public final class AnimationComponentInspector {

    private AnimationComponentInspector() {}

    /**
     * Builds the animation controls (clip combo, play/stop buttons, frame info)
     * and adds them to the given {@code targetPanel}.
     *
     * @param targetPanel  the JPanel to add controls into (typically a GridLayout panel)
     * @param animComp     the AnimationComponent being inspected
     * @param targetObject the owning GameObject (may be null)
     */
    public static void buildControls(JPanel targetPanel, AnimationComponent animComp, GameObject targetObject) {
        // --- Clip selector dropdown ---
        JLabel clipLabel = new JLabel(" Animation Clip:", JLabel.LEFT);
        clipLabel.setForeground(Color.WHITE);
        String[] clipNames = animComp.getClipNames();
        String[] comboItems = clipNames.length > 0 ? clipNames : new String[]{"(No clips)"};
        JComboBox<String> clipCombo = new JComboBox<>(comboItems);
        clipCombo.setToolTipText("Select the animation clip to play during gameplay (toolbar \u25B6). Frame animates when the game loop is running.");
        String currClip = animComp.currentClip;
        if (currClip != null && !currClip.isEmpty()) {
            clipCombo.setSelectedItem(currClip);
        } else {
            clipCombo.setSelectedIndex(0);
        }
        clipCombo.addActionListener(e -> {
            String selected = (String) clipCombo.getSelectedItem();
            if (selected != null && !selected.equals("(No clips)")) {
                animComp.play(selected);
                // Update the currentClip field text too
                try {
                    Field f = animComp.getClass().getField("currentClip");
                    f.set(animComp, selected);
                } catch (Exception ex) {
                    ex.printStackTrace();
                }
                if (Main.activeScene != null) Main.activeScene.markDirty();
                // Rebuild to show updated frame info
                targetPanel.removeAll();
                buildControls(targetPanel, animComp, targetObject);
                targetPanel.revalidate();
                targetPanel.repaint();
            }
        });
        targetPanel.add(clipLabel);
        targetPanel.add(clipCombo);

        // --- Play / Stop buttons row ---
        JPanel animButtonPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 4, 0));
        animButtonPanel.setBackground(Color.DARK_GRAY);

        JButton playBtn = new JButton("Play");
        playBtn.setToolTipText("Resume animation playback. Frames advance during gameplay (toolbar \u25B6). In edit mode, snaps to frame 0 for preview.");
        playBtn.addActionListener(e -> {
            String selected = (String) clipCombo.getSelectedItem();
            if (selected != null && !selected.equals("(No clips)")) {
                animComp.play(selected);
                // Immediately apply frame 0 to SpriteComponent so user sees the first frame
                AnimationComponent.AnimationClip clip = animComp.getClip(selected);
                if (clip != null && targetObject != null) {
                    SpriteComponent sprite = targetObject.GetComponent(SpriteComponent.class);
                    if (sprite != null && clip.frameX != null && clip.frameX.length > 0) {
                        sprite.sourceX = clip.frameX[0];
                        sprite.sourceY = clip.frameY[0];
                        sprite.sourceWidth = clip.frameWidth;
                        sprite.sourceHeight = clip.frameHeight;
                    }
                }
                if (Main.editorPanel != null) Main.editorPanel.repaint();
                if (Main.activeScene != null) Main.activeScene.markDirty();
            }
        });

        JButton stopBtn = new JButton("Stop");
        stopBtn.setToolTipText("Pause animation \u2014 freezes the current frame. Resume with Play. Only advances during gameplay (toolbar \u25B6).");
        stopBtn.addActionListener(e -> {
            animComp.stop();
            // Revert to frame 0 of the current clip so it shows the first frame
            String current = animComp.currentClip;
            if (current != null && !current.isEmpty()) {
                AnimationComponent.AnimationClip clip = animComp.getClip(current);
                if (clip != null && targetObject != null) {
                    SpriteComponent sprite = targetObject.GetComponent(SpriteComponent.class);
                    if (sprite != null && clip.frameX != null && clip.frameX.length > 0) {
                        sprite.sourceX = clip.frameX[0];
                        sprite.sourceY = clip.frameY[0];
                        sprite.sourceWidth = clip.frameWidth;
                        sprite.sourceHeight = clip.frameHeight;
                    }
                }
            }
            if (Main.editorPanel != null) Main.editorPanel.repaint();
            if (Main.activeScene != null) Main.activeScene.markDirty();
        });

        JLabel frameInfoLabel = new JLabel("Frame: " + animComp.getCurrentFrameIndex());
        frameInfoLabel.setForeground(Color.CYAN);

        animButtonPanel.add(playBtn);
        animButtonPanel.add(stopBtn);
        animButtonPanel.add(frameInfoLabel);

        // Use a wrapper panel that spans both columns
        JPanel animControlsWrapper = new JPanel(new BorderLayout());
        animControlsWrapper.setBackground(Color.DARK_GRAY);
        animControlsWrapper.add(animButtonPanel, BorderLayout.CENTER);

        // Add a blank label to fill the label column, then the wrapper on the right
        targetPanel.add(new JLabel(""));
        targetPanel.add(animControlsWrapper);
    }
}