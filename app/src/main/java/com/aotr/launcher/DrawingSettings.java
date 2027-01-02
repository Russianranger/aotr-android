package com.aotr.launcher;

import com.winlator.XServerDisplayActivity;
import com.winlator.container.Container;
import com.winlator.core.EnvVars;

/** Tells DXVK, which draws for the game, what this game needs. */
final class DrawingSettings {
    private static final String CONFIG = "DXVK_CONFIG";
    /**
     * The game reads back what it has written for the graphics chip, such as the corners of grass and of units
     * with many legs. By default, that is in memory that the processor reads very slowly. DXVK has this setting
     * for it, and turns it on for this game by itself, but it only recognizes the folder of an original installation.
     */
    private static final String FOR_GAME = "d3d9.cachedDynamicBuffers = True";

    private DrawingSettings() {}

    /** Call this before the session starts its first program. Settings that the player made in Winlator count more. */
    static void apply(XServerDisplayActivity activity) {
        Container container = activity.getContainer();
        if (container == null || !GameSetup.isOwn(container)) return;
        EnvVars chosen = new EnvVars(container.getEnvVars()), ours = activity.getOverrideEnvVars();
        if (!chosen.has(CONFIG)) ours.put(CONFIG, FOR_GAME);
        // DXVK says which settings and which graphics driver it uses. Winlator turns that off. Not in a file, because that would be in the game's folder
        if (!chosen.has("DXVK_LOG_LEVEL")) ours.put("DXVK_LOG_LEVEL", "info");
        if (!chosen.has("DXVK_LOG_PATH")) ours.put("DXVK_LOG_PATH", "none");
    }
}
