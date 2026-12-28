package com.aotr.launcher.core;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * What to unpack from the mod's installer, and where. On a PC the installer decides this itself. Here
 * it is what it would do in an empty folder, with the choices it suggests.
 */
public final class InstallPlan {
    /** The constant for the folder the game goes to. */
    private static final String GAME = "{app}";
    /** The folder for the game's settings and saves in Windows. The installer's own program works out the first one. */
    private static final String[] SETTINGS = {"{code:getAOTRRoamingDir}", "{userappdata}\\" + OptionsIni.FOLDER};
    /** Where files for that folder wait, inside the game's folder, until there is a Windows to put them in. */
    public static final String APP_DATA = ".aotr-appdata";
    private static final int MOST_EXAMPLES = 5;

    /** The contents of a file, and the paths inside the game's folder where they go. Usually just one. */
    public static final class Item {
        public final InnoSetup.Location location;
        public final List<String> paths = new ArrayList<>();

        private Item(InnoSetup.Location location) {
            this.location = location;
        }
    }

    /** Files that are packed together, and can only be unpacked from the first to the last. */
    public static final class Chunk {
        public final List<Item> items = new ArrayList<>();

        /** Where it starts, and how long it is. */
        public InnoSetup.Location start() {
            return items.get(0).location;
        }

        /** The unpacked size up to the last file that is needed. */
        public long unpackedSize() {
            InnoSetup.Location last = items.get(items.size() - 1).location;
            return last.offset + last.size;
        }
    }

    public final List<Chunk> chunks = new ArrayList<>();
    public final Set<String> folders = new LinkedHashSet<>();
    public final List<RegistryValue> registry = new ArrayList<>();
    /** The number of files, and their size together. */
    public final int files;
    public final long size;
    /** What the installer would also do, for the log. Doesn't contain any registry data, which can hold a serial number. */
    public final List<String> notes = new ArrayList<>();
    /** Files that the game would miss, because they aren't in the installer. Normally empty. */
    public final List<String> missing = new ArrayList<>();

    private final Map<String, List<String>> examples = new TreeMap<>();
    private final Map<String, Integer> counts = new HashMap<>();

    public InstallPlan(InnoSetup setup) {
        Predicate<InnoSetup.Conditions> isWanted = chooser(setup);
        Map<String, InnoSetup.FileEntry> targets = new LinkedHashMap<>();
        Map<String, String> paths = new HashMap<>();
        for (InnoSetup.FileEntry file : setup.files) {
            if (file.isUninstaller || file.isTemporary) continue;
            if (!isWanted.test(file.conditions)) {
                note("Files that aren't chosen by default", file.target);
                continue;
            }
            if (!file.conditions.check.isEmpty()) note("Files with a condition we can't check", file.conditions.check);
            String path = locate(file.target);
            if (path == null) {
                note("Files for other places", file.target);
                continue;
            }
            if (file.location == -1) {
                if (!file.mayNotExist) missing.add(path);
                continue;
            }
            // Windows ignores upper and lower case
            String key = path.toLowerCase(Locale.ENGLISH);
            if (isReplaced(setup, targets.get(key), file)) {
                targets.put(key, file);
                paths.put(key, path);
            }
        }

        Map<InnoSetup.Location, Item> items = new LinkedHashMap<>();
        long total = 0;
        for (Map.Entry<String, InnoSetup.FileEntry> target : targets.entrySet()) {
            Item item = items.computeIfAbsent(setup.locations.get(target.getValue().location), Item::new);
            item.paths.add(paths.get(target.getKey()));
            total += item.location.size;
        }
        files = targets.size();
        size = total;

        List<Item> sorted = new ArrayList<>(items.values());
        sorted.sort(Comparator.<Item>comparingInt((item) -> item.location.firstSlice)
            .thenComparingLong((item) -> item.location.chunkStart).thenComparingLong((item) -> item.location.offset));
        for (Item item : sorted) {
            Chunk last = chunks.isEmpty() ? null : chunks.get(chunks.size() - 1);
            if (last == null || !last.start().sharesChunk(item.location)) chunks.add(last = new Chunk());
            last.items.add(item);
        }

        for (String folder : setup.folders) {
            String path = inGame(folder);
            if (path != null) folders.add(path);
            else note("Folders in other places", folder);
        }
        for (InnoSetup.RegistryEntry entry : setup.registry) if (isWanted.test(entry.conditions)) addRegistry(entry);
        for (InnoSetup.RunEntry run : setup.programs) note("Programs it runs", run.program);
        for (Map.Entry<String, List<String>> group : examples.entrySet()) {
            notes.add(group.getKey() + ": " + counts.get(group.getKey()) + ", such as " + String.join(", ", group.getValue()));
        }
    }

    /** The space that the files take up on storage which hands it out in blocks of this many bytes. */
    public long sizeInBlocks(long block) {
        long total = 0;
        for (Chunk chunk : chunks) for (Item item : chunk.items) {
            total += (item.location.size + block - 1) / block * block * item.paths.size();
        }
        return total;
    }

    /** Whether a file takes the place of an earlier one with the same name, by the same rules as Inno Setup. */
    private static boolean isReplaced(InnoSetup setup, InnoSetup.FileEntry earlier, InnoSetup.FileEntry later) {
        if (earlier == null) return !later.onlyIfThere;
        if (later.onlyIfMissing) return false;
        long old = setup.locations.get(earlier.location).fileVersion;
        long now = setup.locations.get(later.location).fileVersion;
        return later.ignoresVersion || old == -1 || now != -1 && Long.compareUnsigned(now, old) > 0;
    }

    /** Answers for the first type of installation, and all tasks that are on from the start. */
    private static Predicate<InnoSetup.Conditions> chooser(InnoSetup setup) {
        Set<String> chosen = new LinkedHashSet<>();
        String type = setup.types.isEmpty() ? "" : setup.types.get(0).toLowerCase(Locale.ENGLISH);
        for (InnoSetup.Choice component : setup.components) {
            boolean included = Arrays.asList(component.types.toLowerCase(Locale.ENGLISH).split(" ")).contains(type);
            if (component.isFixed || included) chosen.add("component " + component.name.toLowerCase(Locale.ENGLISH));
        }
        for (InnoSetup.Choice task : setup.tasks) {
            if (!task.isUnchecked) chosen.add("task " + task.name.toLowerCase(Locale.ENGLISH));
        }
        String language = setup.languages.isEmpty() ? "" : setup.languages.get(0);
        for (String other : setup.languages) if (other.toLowerCase(Locale.ENGLISH).startsWith("en")) language = other;
        chosen.add("language " + language.toLowerCase(Locale.ENGLISH));

        return (conditions) -> Condition.isMet(conditions.components, (name) -> chosen.contains("component " + name))
            && Condition.isMet(conditions.tasks, (name) -> chosen.contains("task " + name))
            && Condition.isMet(conditions.languages, (name) -> chosen.contains("language " + name));
    }

    /** Where a file goes, inside the game's folder. Null if it belongs somewhere else. */
    private static String locate(String target) {
        for (String folder : SETTINGS) {
            if (!target.regionMatches(true, 0, folder + "\\", 0, folder.length() + 1)) continue;
            String path = inGame(GAME + target.substring(folder.length()));
            return path == null ? null : APP_DATA + "/" + path;
        }
        return inGame(target);
    }

    /** Turns {app}\aotr\data into aotr/data. Null if it is somewhere else, or not known here. */
    static String inGame(String target) {
        if (!target.startsWith(GAME)) return null;
        String path = expand(target.substring(GAME.length()), "");
        if (path == null || !path.isEmpty() && !path.startsWith("\\")) return null;
        StringBuilder result = new StringBuilder();
        for (String part : path.split("\\\\")) {
            if (part.isEmpty() || part.equals(".")) continue;
            if (part.equals("..") || part.indexOf('/') != -1) return null;
            if (result.length() > 0) result.append('/');
            result.append(part);
        }
        return result.toString();
    }

    /** Fills in the game's folder. Null if there are other constants: we don't know what Windows would say. */
    private static String expand(String text, String gameFolder) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c != '{') result.append(c);
            else if (text.startsWith("{{", i)) {
                result.append(c);
                i++;
            }
            else if (text.startsWith(GAME, i)) {
                result.append(gameFolder);
                i += GAME.length() - 1;
            }
            else return null;
        }
        return result.toString();
    }

    private void addRegistry(InnoSetup.RegistryEntry entry) {
        String key = expand(entry.key, "");
        String name = expand(entry.name, "");
        String own = key == null || entry.root != InnoSetup.RegistryEntry.LOCAL_MACHINE ? null : GameRegistry.ownKey(key);
        if (own == null || name == null) {
            note("Registry keys of others", entry.key);
            return;
        }
        String data = expand(entry.data, GameDrive.LETTER + ":");
        if (data != null) switch (entry.type) {
            case TEXT:
            case EXPANDED_TEXT:
                // A drive on its own needs a backslash
                registry.add(RegistryValue.text(own, name.isEmpty() ? null : name, data.equals(GameDrive.LETTER + ":") ? data + "\\" : data));
                return;
            case NUMBER:
                Integer number = parseNumber(data);
                if (number == null) break;
                registry.add(RegistryValue.number(own, name, number));
                return;
            case BINARY:
                StringBuilder digits = new StringBuilder();
                for (char c : entry.data.toCharArray()) digits.append(String.format("%02x", (int)c & 0xff));
                registry.add(RegistryValue.binary(own, name, digits.toString()));
                return;
            case NONE:
                return;
        }
        note("Registry values we can't work out", entry.key + " " + entry.name);
    }

    private static Integer parseNumber(String text) {
        try {
            return text.startsWith("$") ? Integer.parseUnsignedInt(text.substring(1), 16) : (int)Long.parseLong(text);
        }
        catch (NumberFormatException e) {
            return null;
        }
    }

    private void note(String group, String example) {
        counts.merge(group, 1, Integer::sum);
        Collection<String> known = examples.computeIfAbsent(group, (name) -> new ArrayList<>());
        if (known.size() < MOST_EXAMPLES && !known.contains(example)) known.add(example);
    }
}
