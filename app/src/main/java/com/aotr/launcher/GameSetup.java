package com.aotr.launcher;

import android.content.Context;
import android.content.Intent;

import androidx.appcompat.app.AppCompatActivity;

import com.aotr.launcher.core.EngineBuild;
import com.aotr.launcher.core.GameDrive;
import com.aotr.launcher.core.GameRegistry;
import com.aotr.launcher.core.HelperCommand;
import com.aotr.launcher.core.InstallPlan;
import com.aotr.launcher.core.InstallScript;
import com.aotr.launcher.core.LetterCase;
import com.aotr.launcher.core.OptionsIni;
import com.aotr.launcher.core.RegistryValue;
import com.aotr.launcher.core.StartCommand;
import com.aotr.launcher.core.UpdateScript;
import com.aotr.launcher.core.WinePatch;
import com.winlator.XServerDisplayActivity;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.Shortcut;
import com.winlator.core.Callback;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.TarCompressorUtils;
import com.winlator.core.WineRegistryEditor;
import com.winlator.widget.FrameRating;
import com.winlator.xenvironment.RootFS;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.security.SecureRandom;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.function.Function;

/**
 * Gets Winlator ready for the game, and builds the request that starts it. Everything is checked
 * again before each start, but settings the player changed in Winlator's own screens are kept.
 */
final class GameSetup {
    private static final String TITLE = "Age of the Ring";
    private static final String INSTALL_TITLE = "Install Age of the Ring";
    private static final String UPDATE_TITLE = "Update Age of the Ring";
    /** Marks the container (a Windows installation) that belongs to the launcher, with the version of its settings. */
    private static final String OWN_CONTAINER = "aotrLauncher";
    private static final String SETTINGS_VERSION = "2";
    private static final String REGISTRY_STATE = "aotrRegistry";
    private static final String REGISTRY_INSTALLATION = "aotrInstallation";
    private static final String APP_DATA = "AppData/Roaming/" + OptionsIni.FOLDER;
    /** Where the mod's launcher keeps its own files, inside that folder. */
    private static final String UPDATER_FILES = "Launcher Files";
    /** The window of the mod's launcher has 1200 x 760 pixels, which doesn't fit on the game's screen. */
    private static final String UPDATER_SCREEN = "1366x768";
    private static final String APP_DATA_WINDOWS = "C:\\users\\" + RootFS.USER + "\\" + APP_DATA.replace('/', '\\');

    private final AppCompatActivity activity;
    private final LauncherSettings settings;

    GameSetup(AppCompatActivity activity, LauncherSettings settings) {
        this.activity = activity;
        this.settings = settings;
    }

    /** Hands over the request that starts the game, or null if the setup failed. Needs the Windows layer. */
    void prepare(File gameRoot, Callback<Intent> onPrepared) {
        configure(onPrepared, (container) -> {
            prepareGame(container, gameRoot);
            File shortcut = writeShortcut(container, TITLE, StartCommand.PROGRAM, StartCommand.ARGUMENTS, null);
            boolean accelerate = settings.isAccelerated(), measure = settings.isMeasuring();
            // Only this time, because it costs a little speed
            settings.setMeasuring(false);
            return accelerate || measure ? useHelper(container, shortcut, accelerate, measure) : shortcut;
        });
    }

    /** The same for the mod's own launcher, which updates the game. */
    void prepareUpdate(File gameRoot, Callback<Intent> onPrepared) {
        configure(onPrepared, (container) -> {
            prepareGame(container, gameRoot);
            // The mod's launcher keeps its log in there, and crashes without this folder. The installer brings it along
            new File(getAppDataFolder(container), UPDATER_FILES).mkdirs();
            writeScript(container, UpdateScript.SCRIPT, UpdateScript.write());
            settings.setUpdating(true);
            return writeShortcut(container, UPDATE_TITLE, UpdateScript.PROGRAM, UpdateScript.ARGUMENTS, UPDATER_SCREEN);
        });
    }

    /** Has our own Windows program start the game, see {@link HelperCommand}. */
    private File useHelper(Container container, File shortcut, boolean accelerate, boolean measure) {
        File folder = getHelperFolder(container);
        folder.mkdirs();
        if (!TarCompressorUtils.extract(TarCompressorUtils.Type.ZSTD, activity, "helper.tzst", folder)) return shortcut;
        if (accelerate) prepareAddon(container, folder);
        String title = (measure ? "Measure " : "") + TITLE + (accelerate ? " with the BFME2 Accelerator" : "");
        File file = new File(shortcut.getParentFile(), title + ".desktop");
        FileUtils.writeString(file, HelperCommand.shortcut(title, FileUtils.readString(shortcut), accelerate, measure));
        return file;
    }

    /** What the BFME2 Accelerator needs on a device like this: see "The BFME2 Accelerator" in docs/DEVELOPMENT.md. */
    private void prepareAddon(Container container, File folder) {
        // It would only add to the log of the last time
        new File(folder, HelperCommand.ADDON_LOG).delete();
        // In the app's cache, so that Android can clear it when it runs out of space
        File textures = new File(activity.getCacheDir(), "textures");
        textures.mkdirs();
        FileUtils.symlink(textures, new File(folder, HelperCommand.ADDON_TEXTURES));
        // Box64 reads this file in addition to Winlator's. Somebody may have put one of their own there
        File box64 = new File(container.getRootDir(), ".box64rc"), ours = new File(folder, "box64rc");
        String firstLine = FileUtils.readString(ours).split("\n")[0];
        if (!box64.isFile() || FileUtils.readString(box64).startsWith(firstLine)) FileUtils.copy(ours, box64);
    }

    private void prepareGame(Container container, File gameRoot) {
        speedUpWine(gameRoot);
        LetterCase.removeMarkers(gameRoot);
        String drives = GameDrive.with(container.getDrives(), InstallScript.SOURCE_DRIVE, null);
        container.setDrives(GameDrive.withGame(drives, gameRoot));
        applyFpsSetting(container);
        writeRegistry(container, gameRoot);
        container.saveData();
        writeSettings(container, gameRoot);
    }

    /** The same for the mod's installer. The target is a folder that doesn't exist yet. */
    void prepareInstall(File installer, File target, Callback<Intent> onPrepared) {
        configure(onPrepared, (container) -> {
            speedUpWine(target.getParentFile());
            String drives = GameDrive.withGame(container.getDrives(), target.getParentFile());
            container.setDrives(GameDrive.with(drives, InstallScript.SOURCE_DRIVE, installer.getParentFile()));
            // The installer replaces some of our registry values, so the next start has to write them again
            container.putExtra(REGISTRY_STATE, null);
            container.saveData();

            writeScript(container, InstallScript.SCRIPT, InstallScript.write(installer.getName(), target.getName()));
            return writeShortcut(container, INSTALL_TITLE, InstallScript.PROGRAM, InstallScript.ARGUMENTS, null);
        });
    }

    /**
     * Lets Windows programs find files quickly on the storage that this folder is on. Before each start, because a
     * new version of Winlator would replace the library, and the game can move to other storage.
     */
    private void speedUpWine(File folder) {
        WinePatch.apply(new File(RootFS.find(activity).getRootDir(), WinePatch.LIBRARY), LetterCase.isIgnored(folder));
    }

    /**
     * An installer that ran in Windows put its settings file where the game looks for it. That is meant for a PC,
     * so this moves it to where the next start takes it from, together with the settings for a handheld. It also
     * puts the game's engine where {@link GameFolder#complete} takes it from.
     */
    static void moveSettings(Context context, File gameRoot) {
        Container container = findContainer(context);
        if (container == null) return;
        File settings = getAppDataFolder(container), folder = new File(gameRoot, InstallPlan.APP_DATA);
        copyMissing(new File(settings, EngineBuild.FOLDER), new File(folder, EngineBuild.FOLDER));
        File options = new File(settings, OptionsIni.FILE);
        if (!options.isFile() || !folder.isDirectory() && !folder.mkdirs()) return;
        if (FileUtils.copy(options, new File(folder, OptionsIni.FILE))) options.delete();
    }

    /** Where the last run of the installer or the mod's launcher left its results. */
    static File findScriptFolder(Context context) {
        Container container = findContainer(context);
        return container == null ? new File(context.getFilesDir(), "none") : getScriptFolder(container);
    }

    /** The launcher's own container, or null before the first start. */
    static Container findContainer(Context context) {
        return findContainer(new ContainerManager(context));
    }

    /** Where the game and the mod's launcher keep their settings, saves and logs. */
    static File getAppDataFolder(Container container) {
        return new File(container.getUserDir(), APP_DATA);
    }

    /** How much the game draws, as the player set it in the game. */
    static String describeDetail(Container container) {
        File file = new File(getAppDataFolder(container), OptionsIni.FILE);
        return file.isFile() ? OptionsIni.parse(FileUtils.readString(file)).describeDetail() : "not set yet";
    }

    static File getScriptFolder(Container container) {
        return new File(container.getRootDir(), ".wine/drive_c/" + InstallScript.FOLDER);
    }

    /** Where our own Windows program is, and what it noted when it ran last. */
    static File getHelperFolder(Container container) {
        File folder = new File(container.getRootDir(), ".wine/drive_c/" + HelperCommand.FOLDER);
        // The name in test builds 81 to 83, which could only measure
        new File(folder.getParentFile(), "aotr-measure").renameTo(folder);
        return folder;
    }

    /** Puts a script in its folder on drive C, and clears away the results of the last one. */
    private static void writeScript(Container container, String name, String script) {
        File folder = getScriptFolder(container);
        FileUtils.delete(folder);
        folder.mkdirs();
        FileUtils.writeString(new File(folder, name), script);
    }

    private static Container findContainer(ContainerManager manager) {
        for (Container container : manager.getContainers()) {
            if (isOwn(container)) return container;
        }
        return null;
    }

    /** Whether this is the one that the launcher made for the game. The player can make others in Winlator. */
    static boolean isOwn(Container container) {
        return !container.getExtra(OWN_CONTAINER).isEmpty();
    }

    /** Creates our container if needed, and lets the given step write a shortcut to start in it. */
    private void configure(Callback<Intent> onPrepared, Function<Container, File> step) {
        ContainerManager manager = new ContainerManager(activity);
        Callback<Container> onFound = (container) -> Executors.newSingleThreadExecutor().execute(() -> {
            Intent intent = new Intent(activity, XServerDisplayActivity.class);
            intent.putExtra("container_id", container.id);
            updateSettings(container);
            intent.putExtra("shortcut_path", step.apply(container).getPath());
            activity.runOnUiThread(() -> onPrepared.call(intent));
        });

        Container found = findContainer(manager);
        if (found != null) onFound.call(found);
        else manager.createContainerAsync(describeContainer(), (container) -> {
            if (container == null) onPrepared.call(null);
            else onFound.call(container);
        });
    }

    /**
     * The first test builds turned off Wine's esync, because starts seemed to fail with it. The cause
     * was another one, so this turns it on again, once. The step after this saves the container.
     */
    private static void updateSettings(Container container) {
        if (container.getExtra(OWN_CONTAINER).equals(SETTINGS_VERSION)) return;
        EnvVars envVars = new EnvVars(container.getEnvVars());
        envVars.put("WINEESYNC", "1");
        container.setEnvVars(envVars.toString());
        container.putExtra(OWN_CONTAINER, SETTINGS_VERSION);
    }

    private JSONObject describeContainer() {
        try {
            return new JSONObject()
                .put("name", TITLE)
                .put("wincomponents", Container.DEFAULT_WINCOMPONENTS)
                .put("graphicsDriver", GraphicsDrivers.getDefaultDriver(activity))
                .put("extraData", new JSONObject().put(OWN_CONTAINER, SETTINGS_VERSION));
        }
        catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Leaves Winlator's more detailed display alone if the player chose that one. */
    private void applyFpsSetting(Container container) {
        if (!settings.isShowFps()) container.setHUDMode((byte)FrameRating.Mode.DISABLED.ordinal());
        else if (container.getHUDMode() == FrameRating.Mode.DISABLED.ordinal()) container.setHUDMode((byte)FrameRating.Mode.SIMPLE.ordinal());
    }

    private static void writeRegistry(Container container, File gameRoot) {
        List<RegistryValue> values = GameRegistry.forGame(FileUtils.read(new File(gameRoot, GameRegistry.EXPORT)), APP_DATA_WINDOWS);
        EngineBuild engine = EngineBuild.find(new File(gameRoot, InstallPlan.APP_DATA));
        if (engine != null) values.add(GameRegistry.engineVersion(engine.version));
        // The mod's launcher changes the version when it updates the game. After that, ours only counts for another installation
        String installation = gameRoot.getPath();
        for (RegistryValue value : values) if (GameRegistry.isVersion(value)) installation += " " + value.data;
        boolean isKnown = installation.equals(container.getExtra(REGISTRY_INSTALLATION));
        if (isKnown) values.removeIf(GameRegistry::isVersion);
        String state = Integer.toHexString(values.toString().hashCode());
        if (isKnown && state.equals(container.getExtra(REGISTRY_STATE))) return;

        try (WineRegistryEditor editor = new WineRegistryEditor(new File(container.getRootDir(), ".wine/system.reg"))) {
            for (RegistryValue value : values) {
                switch (value.type) {
                    case TEXT:
                        editor.setStringValue(value.key, value.name, value.data);
                        break;
                    case NUMBER:
                        editor.setDwordValue(value.key, value.name, value.asNumber());
                        break;
                    case BINARY:
                        editor.setHexValue(value.key, value.name, value.data);
                        break;
                }
            }
            for (String[] keys : GameRegistry.SERIAL_KEYS) {
                String serial = editor.getStringValue(keys[0], null, "");
                if (serial.isEmpty()) serial = GameRegistry.makeUpSerial(new SecureRandom());
                for (String key : keys) editor.setStringValue(key, null, serial);
            }
        }
        container.putExtra(REGISTRY_INSTALLATION, installation);
        container.putExtra(REGISTRY_STATE, state);
    }

    /** Puts the settings files that the installer brought along where Windows looks for them, unless there are some already. */
    private static void writeSettings(Container container, File gameRoot) {
        File folder = getAppDataFolder(container);
        File fromInstaller = new File(gameRoot, InstallPlan.APP_DATA);
        // For the first start only: after that the file belongs to the game and the player
        File options = new File(folder, OptionsIni.FILE);
        if (!options.isFile()) {
            folder.mkdirs();
            String[] size = Container.DEFAULT_SCREEN_SIZE.split("x");
            byte[] base = FileUtils.read(new File(fromInstaller, OptionsIni.FILE));
            FileUtils.writeString(options, OptionsIni.defaults(base, Integer.parseInt(size[0]), Integer.parseInt(size[1])).toString());
        }
        copyMissing(fromInstaller, folder);
    }

    private static void copyMissing(File from, File to) {
        File[] files = from.listFiles();
        if (files != null) for (File file : files) {
            File target = new File(to, file.getName());
            if (file.isDirectory()) copyMissing(file, target);
            else if (!target.exists() && !file.getName().startsWith(".")) {
                to.mkdirs();
                FileUtils.copy(file, target);
            }
        }
    }

    /** The screen size is for programs that need another one than the game. */
    private File writeShortcut(Container container, String title, String program, String arguments, String screenSize) {
        File file = new File(container.getUserDir(), "Desktop/" + title + ".desktop");
        String text = StartCommand.shortcut(title, program);
        // Winlator keeps the player's settings for this start in the same file, so it is only replaced for another program
        if (!file.isFile() || !FileUtils.readString(file).startsWith(text)) FileUtils.writeString(file, text);

        Shortcut shortcut = new Shortcut(container, file);
        shortcut.putExtra("execArgs", arguments);
        if (screenSize != null && shortcut.getExtra("screenSize").isEmpty()) shortcut.putExtra("screenSize", screenSize);
        int layout = ControllerLayout.apply(activity);
        if (!ControllerLayout.exists(activity, shortcut.getExtra("controlsProfile"))) {
            shortcut.putExtra("controlsProfile", String.valueOf(layout));
        }
        shortcut.saveData();
        return file;
    }
}
