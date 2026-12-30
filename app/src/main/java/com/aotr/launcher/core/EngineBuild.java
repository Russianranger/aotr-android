package com.aotr.launcher.core;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * The game's engine, the way the mod's installer brings it since version 10.1. It isn't in the game's folder, but
 * with the settings of the mod's own launcher, which copies it into the game when it starts for the first time.
 * This does the same, so that the game runs without that launcher.
 *
 * A list next to the files says what they are for. One of them becomes rotwk/game.dat. Another one is a variant for
 * matches over the internet, which nobody needs here. Any others go to the same place inside rotwk.
 */
public final class EngineBuild {
    /** Where the mod's launcher keeps its engines, inside the folder for the game's settings. Each is in a folder named after its version. */
    public static final String FOLDER = "Launcher Files/engine";
    private static final String LIST = "engine_manifest.json";
    private static final int FORMAT = 1;
    /** The files in here don't go to the same place in the game. */
    private static final String VARIANTS = "gamedats/";
    /** Only plain names, so that no path can lead out of the game's folder. */
    private static final String SAFE_PATH = "[A-Za-z0-9][A-Za-z0-9._ -]*(/[A-Za-z0-9][A-Za-z0-9._ -]*)*";

    public final String version;
    private final File folder;
    /** Where each file goes inside rotwk. The program comes last, because the game counts as complete once it is there. */
    private final Map<String, String> targets = new LinkedHashMap<>();
    private final Map<String, String> checksums = new LinkedHashMap<>();

    /** Finds the newest engine in the folder for the game's settings. Null if there is none, or none with all of its files. */
    public static EngineBuild find(File settings) {
        File[] folders = new File(settings, FOLDER).listFiles();
        EngineBuild newest = null;
        if (folders != null) for (File folder : folders) {
            if (!new File(folder, LIST).isFile()) continue;
            try {
                EngineBuild found = new EngineBuild(folder);
                if (newest == null || compare(found.version, newest.version) > 0) newest = found;
            }
            catch (IOException | JSONException e) {
                // The mod's launcher can still download it
            }
        }
        return newest;
    }

    private EngineBuild(File folder) throws IOException, JSONException {
        this.folder = folder;
        JSONObject list = new JSONObject(new String(Files.readAllBytes(new File(folder, LIST).toPath()), StandardCharsets.UTF_8));
        version = list.getString("version");
        if (list.getInt("format") != FORMAT || !version.equals(folder.getName()) || !version.matches("\\d+(\\.\\d+)*")) {
            throw new IOException("Another kind of engine: " + folder);
        }
        JSONObject files = list.getJSONObject("files");
        for (Iterator<String> names = files.keys(); names.hasNext();) {
            String name = names.next();
            JSONObject file = files.getJSONObject(name);
            if (!name.matches(SAFE_PATH) || new File(folder, name).length() != file.getLong("file_size")) {
                throw new IOException("Not complete: " + folder);
            }
            checksums.put(name, file.getString("checksum"));
            if (!name.startsWith(VARIANTS)) targets.put(name, name);
        }
        String program = list.getString("game_dat");
        if (!checksums.containsKey(program)) throw new IOException("Without a program: " + folder);
        targets.put(program, GameFolder.PROGRAM);
    }

    /** Copies the engine into the game's folder. If this fails, the game doesn't get its program. */
    public void install(File gameRoot) throws IOException {
        for (Map.Entry<String, String> file : targets.entrySet()) {
            byte[] data = Files.readAllBytes(new File(folder, file.getKey()).toPath());
            if (!checksum(data).equalsIgnoreCase(checksums.get(file.getKey()))) throw new IOException("Damaged: " + new File(folder, file.getKey()));
            File target = new File(gameRoot, GameFolder.ENGINE + "/" + file.getValue()), part = new File(target.getPath() + ".part");
            Files.createDirectories(target.getParentFile().toPath());
            Files.write(part.toPath(), data);
            Files.move(part.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING);
        }
    }

    private static String checksum(byte[] data) {
        try {
            StringBuilder text = new StringBuilder();
            for (byte b : MessageDigest.getInstance("SHA-256").digest(data)) text.append(String.format(Locale.ENGLISH, "%02x", b));
            return text.toString();
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    private static int compare(String version, String other) {
        String[] numbers = version.split("\\."), others = other.split("\\.");
        for (int i = 0; i < Math.max(numbers.length, others.length); i++) {
            int difference = Integer.compare(i < numbers.length ? Integer.parseInt(numbers[i]) : 0, i < others.length ? Integer.parseInt(others[i]) : 0);
            if (difference != 0) return difference;
        }
        return 0;
    }
}
