package com.aotr.launcher.core;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The registry values the mod's installer writes on a PC. A copied game folder doesn't bring them
 * along, so we write them ourselves.
 */
public final class GameRegistry {
    static final String AOTR = "Software\\Wow6432Node\\AotR";
    static final String WITCH_KING = AOTR + "\\Standalone\\The Lord of the Rings, The Rise of the Witch-king";
    static final String BATTLE_2 = AOTR + "\\Standalone\\The Battle for Middle-earth II";
    private static final String STANDALONE = AOTR + "\\Standalone\\";
    /** Where the original games keep their values, each under its own name. */
    static final String ORIGINALS = "Software\\Wow6432Node\\Electronic Arts\\Electronic Arts\\";
    private static final String HIVE = "HKEY_LOCAL_MACHINE\\";
    /** An optional file next to the game's three folders, with the values from an installation. */
    public static final String EXPORT = "aotr.reg";

    private GameRegistry() {}

    /**
     * Everything to write before a start: our own reconstruction, corrected by an export from a
     * working install if there is one.
     */
    public static List<RegistryValue> forGame(byte[] export, String appDataFolder) {
        Map<String, RegistryValue> values = new LinkedHashMap<>();
        for (RegistryValue value : defaults(appDataFolder)) put(values, value);
        if (export != null) for (RegistryValue value : fromExport(export, appDataFolder)) put(values, value);

        // The mod's own launcher is said to fill in the original games' keys while it runs. We start
        // the game without it, so they get the same values. Nothing else in our container uses them.
        for (RegistryValue value : new ArrayList<>(values.values())) {
            if (value.key.regionMatches(true, 0, STANDALONE, 0, STANDALONE.length())) {
                put(values, value.withKey(ORIGINALS + value.key.substring(STANDALONE.length())));
            }
        }
        return new ArrayList<>(values.values());
    }

    /** Windows ignores upper and lower case in the names of keys and values. */
    private static void put(Map<String, RegistryValue> values, RegistryValue value) {
        values.put((value.key + "\n" + value.name).toLowerCase(Locale.ENGLISH), value);
    }

    /**
     * Our best reconstruction. StandalonePath, InstallPath, AppDataPath and UserDataLeafName are
     * read by other tools for the mod. The rest, and the whole key for the second game, follow the
     * original games' keys and still have to be compared with a real install.
     */
    public static List<RegistryValue> defaults(String appDataFolder) {
        return Arrays.asList(
            RegistryValue.text(AOTR, "StandalonePath", GameDrive.path()),
            RegistryValue.text(AOTR, "InstallPath", GameDrive.path(GameFolder.MOD)),
            RegistryValue.text(AOTR, "AppDataPath", appDataFolder),

            RegistryValue.text(WITCH_KING, "InstallPath", GameDrive.path(GameFolder.ENGINE, "")),
            RegistryValue.text(WITCH_KING, "Language", "english"),
            RegistryValue.number(WITCH_KING, "MapPackVersion", 0x00010000),
            RegistryValue.number(WITCH_KING, "UseLocalUserMaps", 0),
            RegistryValue.text(WITCH_KING, "UserDataLeafName", OptionsIni.FOLDER),
            RegistryValue.number(WITCH_KING, "Version", 0x00020001),

            RegistryValue.text(BATTLE_2, "InstallPath", GameDrive.path(GameFolder.BASE_GAME, "")),
            RegistryValue.text(BATTLE_2, "Language", "english"),
            RegistryValue.number(BATTLE_2, "MapPackVersion", 0x00010000),
            RegistryValue.number(BATTLE_2, "UseLocalUserMaps", 0),
            RegistryValue.text(BATTLE_2, "UserDataLeafName", OptionsIni.FOLDER),
            RegistryValue.number(BATTLE_2, "Version", 0x00010006)
        );
    }

    /** Writes values the way Windows exports them, for {@link #fromExport}. */
    static String export(List<RegistryValue> values) {
        StringBuilder text = new StringBuilder("Windows Registry Editor Version 5.00\r\n");
        String key = null;
        for (RegistryValue value : values) {
            if (!value.key.equals(key)) text.append("\r\n[").append(HIVE).append(value.key).append("]\r\n");
            key = value.key;
            text.append(value.name == null ? "@" : quote(value.name)).append('=');
            switch (value.type) {
                case TEXT:
                    text.append(quote(value.data));
                    break;
                case NUMBER:
                    text.append("dword:").append(value.data);
                    break;
                case BINARY:
                    text.append("hex:").append(value.data.replaceAll("(..)(?!$)", "$1,"));
                    break;
            }
            text.append("\r\n");
        }
        return text.toString();
    }

    private static String quote(String text) {
        return '"' + text.replace("\\", "\\\\").replace("\"", "\\\"") + '"';
    }

    /**
     * Reads a .reg file exported from a working install, and points its paths at our drive. Only
     * the mod's own keys are used, so nothing else in the file can change the registry.
     */
    public static List<RegistryValue> fromExport(byte[] file, String appDataFolder) {
        List<RegistryValue> values = parse(decode(file));

        String oldRoot = null;
        for (RegistryValue value : values) {
            if (value.type != RegistryValue.Type.TEXT || value.name == null) continue;
            String path = trimSlash(value.data);
            if (value.key.equalsIgnoreCase(AOTR) && value.name.equalsIgnoreCase("StandalonePath")) {
                oldRoot = path;
                break;
            }
            String modFolder = "\\" + GameFolder.MOD;
            if (value.key.equalsIgnoreCase(AOTR) && value.name.equalsIgnoreCase("InstallPath")
                && path.toLowerCase(Locale.ENGLISH).endsWith(modFolder)) {
                oldRoot = path.substring(0, path.length() - modFolder.length());
            }
        }

        List<RegistryValue> result = new ArrayList<>();
        for (RegistryValue value : values) {
            if (value.type == RegistryValue.Type.TEXT && "AppDataPath".equalsIgnoreCase(value.name)) {
                result.add(value.withText(appDataFolder));
            }
            else if (value.type == RegistryValue.Type.TEXT && oldRoot != null && isInside(value.data, oldRoot)) {
                String rest = value.data.substring(oldRoot.length());
                result.add(value.withText(GameDrive.LETTER + ":" + (rest.isEmpty() ? "\\" : rest)));
            }
            else result.add(value);
        }
        return result;
    }

    private static boolean isInside(String path, String folder) {
        return path.regionMatches(true, 0, folder, 0, folder.length())
            && (path.length() == folder.length() || path.charAt(folder.length()) == '\\');
    }

    private static String trimSlash(String path) {
        return path.endsWith("\\") ? path.substring(0, path.length() - 1) : path;
    }

    /** Windows exports UTF-16 and Wine exports UTF-8 or UTF-16. */
    private static String decode(byte[] file) {
        if (file.length >= 2 && (file[0] & 0xff) == 0xff && (file[1] & 0xff) == 0xfe) {
            return new String(file, 2, file.length - 2, StandardCharsets.UTF_16LE);
        }
        String text = new String(file, StandardCharsets.UTF_8);
        return text.startsWith("\uFEFF") ? text.substring(1) : text;
    }

    private static List<RegistryValue> parse(String text) {
        List<RegistryValue> values = new ArrayList<>();
        // Long binary values continue on the next line after a backslash
        String joined = text.replaceAll("\\\\\r?\n[ \t]*", "");
        String key = null;
        for (String line : joined.split("\r?\n")) {
            line = line.trim();
            if (line.startsWith("[") && line.endsWith("]")) {
                key = line.substring(1, line.length() - 1);
                key = key.regionMatches(true, 0, HIVE, 0, HIVE.length()) ? ownKey(key.substring(HIVE.length())) : null;
            }
            else if (key != null) {
                RegistryValue value = parseValue(key, line);
                if (value != null) values.add(value);
            }
        }
        return values;
    }

    /** Turns a key into Wine's spelling, or returns null if it isn't one of the mod's. */
    static String ownKey(String key) {
        for (String start : new String[]{"SOFTWARE\\WOW6432Node\\AotR", "SOFTWARE\\AotR"}) {
            if (isInside(key, start)) return AOTR + key.substring(start.length());
        }
        return null;
    }

    private static RegistryValue parseValue(String key, String line) {
        String name;
        String data;
        if (line.startsWith("@=")) {
            name = null;
            data = line.substring(2);
        }
        else if (line.startsWith("\"")) {
            int end = endOfQuotes(line);
            if (end == -1 || !line.startsWith("=", end + 1)) return null;
            name = unescape(line.substring(1, end));
            data = line.substring(end + 2);
        }
        else return null;

        if (data.startsWith("\"")) {
            int end = endOfQuotes(data);
            return end == -1 ? null : RegistryValue.text(key, name, unescape(data.substring(1, end)));
        }
        if (data.startsWith("dword:")) {
            try {
                return RegistryValue.number(key, name, Integer.parseUnsignedInt(data.substring(6).trim(), 16));
            }
            catch (NumberFormatException e) {
                return null;
            }
        }
        if (data.startsWith("hex:")) return RegistryValue.binary(key, name, data.substring(4).replaceAll("[^0-9a-fA-F]", ""));
        return null;
    }

    private static int endOfQuotes(String text) {
        for (int i = 1; i < text.length(); i++) {
            if (text.charAt(i) == '\\') i++;
            else if (text.charAt(i) == '"') return i;
        }
        return -1;
    }

    private static String unescape(String text) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < text.length()) c = text.charAt(++i);
            result.append(c);
        }
        return result.toString();
    }
}
