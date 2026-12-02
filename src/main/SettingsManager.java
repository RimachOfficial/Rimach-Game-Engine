package main;

import java.awt.Component;
import java.awt.Container;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Toolkit;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.util.Properties;
import javax.swing.JFrame;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;

public class SettingsManager {
    // Default Global Settings
    public static int windowWidth = 1280;
    public static int windowHeight = 720;
    public static float globalScale = 1.0f;
    public static int baseFontSize = 12; 
    public static boolean isMaximized = false;
    public static Font uiFont = new Font("SansSerif", Font.PLAIN, baseFontSize);

    /** Internal game resolution (width × height) — independent of window size. */
    public static int gameResWidth  = 768;
    public static int gameResHeight = 432;

    // Asset folders and audio volumes live in engine.EngineSettings, so the runtime
    // can use them without the editor. This class loads and saves the volumes.

    /**
     * Reconfigures all asset directories to point at a given base assets folder.
     * <p>
     * Call this <b>before</b> any texture/scene/tilemap loading code runs.
     * Designed for the standalone player where the assets folder lives
     * next to the native executable rather than relative to the project root.
     * </p>
     *
     * @param assetsRoot absolute or relative path to the base assets directory
     *                   (e.g. {@code "./assets"} or {@code "/opt/myGame/assets"})
     */
    public static void configureForStandalone(String assetsRoot) {
        engine.EngineSettings.configureForStandalone(assetsRoot);
    }

    private static final String SETTINGS_FILE = "settings.properties";

    /**
     * Returns a base size multiplied by the current global scale.
     * All panel dimensions and UI measurements should use this method
     * so they respond to the user's scale setting.
     *
     * @param base the unscaled size (design units)
     * @return the scaled size (base * globalScale), minimum 1
     */
    public static int getScaledSize(int base) {
        return Math.max(1, (int) (base * globalScale));
    }

    // Load settings from file (Call this on app startup)
    public static void loadSettings() {
        Properties props = new Properties();
        try (FileInputStream in = new FileInputStream(SETTINGS_FILE)) {
            props.load(in);
            engine.EngineSettings.masterVolume = Float.parseFloat(props.getProperty("masterVolume", "1.0"));
            engine.EngineSettings.sfxVolume = Float.parseFloat(props.getProperty("sfxVolume", "1.0"));
            engine.EngineSettings.musicVolume = Float.parseFloat(props.getProperty("musicVolume", "1.0"));
            windowWidth = Integer.parseInt(props.getProperty("windowWidth", "1280"));
            windowHeight = Integer.parseInt(props.getProperty("windowHeight", "720"));
            globalScale = Float.parseFloat(props.getProperty("globalScale", "1.0"));
            baseFontSize = Integer.parseInt(props.getProperty("baseFontSize", "12"));
            isMaximized = Boolean.parseBoolean(props.getProperty("isMaximized", "false"));
            gameResWidth  = Integer.parseInt(props.getProperty("gameResWidth", "768"));
            gameResHeight = Integer.parseInt(props.getProperty("gameResHeight", "432"));
            
            uiFont = new Font("SansSerif", Font.PLAIN, baseFontSize);
        } catch (IOException | NumberFormatException e) {
            System.out.println("No existing settings found or file unreadable. Using defaults.");
        }
    }

    // Save settings to file (Call this on app close or apply)
    public static void saveSettings() {
        Properties props = new Properties();
        props.setProperty("masterVolume", String.valueOf(engine.EngineSettings.masterVolume));
        props.setProperty("sfxVolume", String.valueOf(engine.EngineSettings.sfxVolume));
        props.setProperty("musicVolume", String.valueOf(engine.EngineSettings.musicVolume));
        props.setProperty("windowWidth", String.valueOf(windowWidth));
        props.setProperty("windowHeight", String.valueOf(windowHeight));
        props.setProperty("globalScale", String.valueOf(globalScale));
        props.setProperty("baseFontSize", String.valueOf(baseFontSize));
        props.setProperty("isMaximized", String.valueOf(isMaximized));
        props.setProperty("gameResWidth", String.valueOf(gameResWidth));
        props.setProperty("gameResHeight", String.valueOf(gameResHeight));

        try (FileOutputStream out = new FileOutputStream(SETTINGS_FILE)) {
            props.store(out, "Rimach Engine Preferences");
        } catch (IOException e) {
            System.err.println("Failed to save settings: " + e.getMessage());
        }
    }

    // Update settings and refresh the UI
    public static void applySettings(int width, int height, float scale, int fontSize, boolean maximize, JFrame mainWindow) {
        windowWidth = width;
        windowHeight = height;
        globalScale = scale;
        baseFontSize = fontSize;
        isMaximized = maximize;

        // Auto-save whenever settings are explicitly applied
        saveSettings();

        float effectiveScale = globalScale;

        if (mainWindow != null) {
            if (isMaximized) {
                Dimension screenSize = Toolkit.getDefaultToolkit().getScreenSize();
                float scaleX = (float) screenSize.width / windowWidth;
                float scaleY = (float) screenSize.height / windowHeight;
                float autoScale = Math.min(scaleX, scaleY); 
                effectiveScale = autoScale * globalScale;
                mainWindow.setExtendedState(JFrame.MAXIMIZED_BOTH);
            } else {
                mainWindow.setExtendedState(JFrame.NORMAL);
                mainWindow.setSize((int)(windowWidth * effectiveScale), (int)(windowHeight * effectiveScale));
            }

            int scaledFontSize = Math.max(1, (int)(baseFontSize * effectiveScale));
            uiFont = new Font("SansSerif", Font.PLAIN, scaledFontSize);

            setUIManagerFont(new javax.swing.plaf.FontUIResource(uiFont));
            updateFontRecursive(mainWindow, uiFont);

            SwingUtilities.updateComponentTreeUI(mainWindow);
            mainWindow.revalidate();
            mainWindow.repaint();
        }
    }

    private static void setUIManagerFont(javax.swing.plaf.FontUIResource f) {
        java.util.Enumeration<Object> keys = UIManager.getDefaults().keys();
        while (keys.hasMoreElements()) {
            Object key = keys.nextElement();
            Object value = UIManager.get(key);
            if (value instanceof javax.swing.plaf.FontUIResource) {
                UIManager.put(key, f);
            }
        }
    }

    private static void updateFontRecursive(Container container, Font font) {
        for (Component c : container.getComponents()) {
            c.setFont(font);
            if (c instanceof Container) {
                updateFontRecursive((Container) c, font);
            }
        }
    }
}