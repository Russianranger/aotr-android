package com.aotr.launcher;

import android.content.Context;

import com.winlator.box64.Box64Preset;
import com.winlator.box64.Box64PresetManager;
import com.winlator.core.EnvVars;

/**
 * How Box64 translates the game for the device's processor. With Winlator's own Performance preset,
 * about half of all starts hung on our test machine. Ours puts three of its switches back to
 * Box64's defaults, which cured that. See "Starts that hang" in docs/DEVELOPMENT.md.
 */
final class TranslationPreset {
    private static final String NAME = "Age of the Ring";

    private TranslationPreset() {}

    /** Adds the preset to Winlator's list if it isn't there, and returns its id. Players can edit it. */
    static String getId(Context context) {
        for (Box64Preset preset : Box64PresetManager.getPresets(context)) {
            if (preset.isCustom() && preset.name.equals(NAME)) return preset.id;
        }

        EnvVars switches = Box64PresetManager.getEnvVars(context, Box64Preset.PERFORMANCE);
        switches.put("BOX64_DYNAREC_FORWARD", "128");
        switches.put("BOX64_DYNAREC_CALLRET", "2");
        switches.put("BOX64_DYNAREC_WEAKBARRIER", "1");
        String id = Box64Preset.CUSTOM + "-" + Box64PresetManager.getNextPresetId(context);
        Box64PresetManager.editPreset(context, null, NAME, switches);
        return id;
    }
}
