package com.aotr.launcher.core;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The game's settings file. It has to exist before the first start: without it the game times the
 * processor with a test from 2005, which can crash on a modern one.
 */
public final class OptionsIni {
    /** Under the player's Windows application data folder. */
    public static final String FOLDER = "Age of the Ring";
    public static final String FILE = "Options.ini";

    private final Map<String, String> values = new LinkedHashMap<>();

    /**
     * Settings that favor a steady frame rate over looks, for a first start on a handheld. Everything that has
     * nothing to do with that comes from the file in the mod's installer. The file is null if there isn't one.
     */
    public static OptionsIni defaults(byte[] fromInstaller, int width, int height) {
        OptionsIni options = fromInstaller == null ? new OptionsIni() : parse(new String(fromInstaller, StandardCharsets.ISO_8859_1));
        options.values.putIfAbsent("AllHealthBars", "no");
        options.values.putIfAbsent("AlternateMouseSetup", "no");
        options.values.putIfAbsent("AmbientVolume", "60");
        options.set("AnimationLOD", "Low");
        options.values.putIfAbsent("AudioLOD", "High");
        options.values.putIfAbsent("Brightness", "50");
        options.set("DecalLOD", "Low");
        options.set("EffectsLOD", "Low");
        options.values.putIfAbsent("FlashTutorial", "0");
        options.values.putIfAbsent("HasSeenLogoMovies", "yes");
        options.set("IdealStaticGameLOD", "Medium");
        options.values.putIfAbsent("IsThreadedLoad", "yes");
        options.set("ModelLOD", "Medium");
        options.values.putIfAbsent("MovieVolume", "80");
        options.values.putIfAbsent("MusicVolume", "60");
        options.values.putIfAbsent("SFXVolume", "80");
        options.values.putIfAbsent("ScrollFactor", "50");
        options.set("ShaderLOD", "Medium");
        options.set("ShadowLOD", "Low");
        options.set("StaticGameLOD", "Custom");
        options.set("TerrainLOD", "Medium");
        options.set("TextureQualityLOD", "Medium");
        options.values.putIfAbsent("TimesInGame", "1");
        options.values.putIfAbsent("UseEAX3", "no");
        options.values.putIfAbsent("VoiceVolume", "80");
        options.set("WaterLOD", "Low");
        options.setResolution(width, height);
        return options;
    }

    public static OptionsIni parse(String text) {
        OptionsIni options = new OptionsIni();
        for (String line : text.split("\r?\n")) {
            int equals = line.indexOf('=');
            if (equals > 0) options.set(line.substring(0, equals).trim(), line.substring(equals + 1).trim());
        }
        return options;
    }

    public String get(String name) {
        return values.get(name);
    }

    public void set(String name, String value) {
        values.put(name, value);
    }

    public void setResolution(int width, int height) {
        set("Resolution", width + " " + height);
    }

    /** How much the game draws, for the log. Leaves out the other settings, such as the player's address. */
    public String describeDetail() {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            String name = entry.getKey();
            if (!name.endsWith("LOD") && !name.endsWith("Decals") && !name.equals("Resolution") && !name.equals("IsThreadedLoad")) continue;
            text.append(text.length() == 0 ? "" : ", ").append(name).append(' ').append(entry.getValue());
        }
        return text.toString();
    }

    /** The file as the game writes it, with Windows line endings. */
    @Override
    public String toString() {
        StringBuilder text = new StringBuilder();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            text.append(entry.getKey()).append(" = ").append(entry.getValue()).append("\r\n");
        }
        return text.toString();
    }
}
