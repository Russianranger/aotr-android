package com.aotr.launcher;

import android.content.Intent;

import androidx.appcompat.app.AppCompatActivity;

import com.aotr.launcher.core.GameDrive;
import com.aotr.launcher.core.GameRegistry;
import com.aotr.launcher.core.OptionsIni;
import com.aotr.launcher.core.RegistryValue;
import com.aotr.launcher.core.StartCommand;
import com.winlator.XServerDisplayActivity;
import com.winlator.container.Container;
import com.winlator.container.ContainerManager;
import com.winlator.container.GraphicsDrivers;
import com.winlator.container.Shortcut;
import com.winlator.core.Callback;
import com.winlator.core.EnvVars;
import com.winlator.core.FileUtils;
import com.winlator.core.WineRegistryEditor;
import com.winlator.widget.FrameRating;
import com.winlator.xenvironment.RootFS;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Executors;

/**
 * Gets Winlator ready for the game, and builds the request that starts it. Everything is checked
 * again before each start, but settings the player changed in Winlator's own screens are kept.
 */
final class GameSetup {
    private static final String TITLE = "Age of the Ring";
    /** Marks the container (a Windows installation) that belongs to the launcher. */
    private static final String OWN_CONTAINER = "aotrLauncher";
    private static final String REGISTRY_STATE = "aotrRegistry";
    /** An optional registry export from a working install, next to the game's three folders. */
    private static final String REGISTRY_EXPORT = "aotr.reg";
    private static final String APP_DATA = "AppData/Roaming/" + OptionsIni.FOLDER;
    private static final String APP_DATA_WINDOWS = "C:\\users\\" + RootFS.USER + "\\" + APP_DATA.replace('/', '\\');

    private final AppCompatActivity activity;
    private final LauncherSettings settings;

    GameSetup(AppCompatActivity activity, LauncherSettings settings) {
        this.activity = activity;
        this.settings = settings;
    }

    /** Hands over the request that starts the game, or null if the setup failed. Needs the Windows layer. */
    void prepare(File gameRoot, Callback<Intent> onPrepared) {
        ContainerManager manager = new ContainerManager(activity);
        for (Container container : manager.getContainers()) {
            if (!container.getExtra(OWN_CONTAINER).isEmpty()) {
                configure(container, gameRoot, onPrepared);
                return;
            }
        }

        manager.createContainerAsync(describeContainer(), (container) -> {
            if (container == null) onPrepared.call(null);
            else configure(container, gameRoot, onPrepared);
        });
    }

    private JSONObject describeContainer() {
        // Wine's esync made about half of all starts hang on our test machine.
        // See "Starts that hang" in docs/DEVELOPMENT.md before turning it back on.
        EnvVars envVars = new EnvVars(Container.DEFAULT_ENV_VARS);
        envVars.put("WINEESYNC", "0");
        try {
            return new JSONObject()
                .put("name", TITLE)
                .put("wincomponents", Container.DEFAULT_WINCOMPONENTS)
                .put("graphicsDriver", GraphicsDrivers.getDefaultDriver(activity))
                .put("envVars", envVars.toString())
                .put("extraData", new JSONObject().put(OWN_CONTAINER, "1"));
        }
        catch (JSONException e) {
            throw new IllegalStateException(e);
        }
    }

    private void configure(Container container, File gameRoot, Callback<Intent> onPrepared) {
        Executors.newSingleThreadExecutor().execute(() -> {
            container.setDrives(GameDrive.withGame(container.getDrives(), gameRoot));
            applyFpsSetting(container);
            writeRegistry(container, gameRoot);
            container.saveData();
            writeOptions(container);

            Intent intent = new Intent(activity, XServerDisplayActivity.class);
            intent.putExtra("container_id", container.id);
            intent.putExtra("shortcut_path", writeShortcut(container).getPath());
            activity.runOnUiThread(() -> onPrepared.call(intent));
        });
    }

    /** Leaves Winlator's more detailed display alone if the player chose that one. */
    private void applyFpsSetting(Container container) {
        if (!settings.isShowFps()) container.setHUDMode((byte)FrameRating.Mode.DISABLED.ordinal());
        else if (container.getHUDMode() == FrameRating.Mode.DISABLED.ordinal()) container.setHUDMode((byte)FrameRating.Mode.SIMPLE.ordinal());
    }

    private static void writeRegistry(Container container, File gameRoot) {
        List<RegistryValue> values = Collections.emptyList();
        byte[] export = FileUtils.read(new File(gameRoot, REGISTRY_EXPORT));
        if (export != null) values = GameRegistry.fromExport(export, APP_DATA_WINDOWS);
        if (values.isEmpty()) values = GameRegistry.defaults(APP_DATA_WINDOWS);

        String state = Integer.toHexString(values.toString().hashCode());
        if (state.equals(container.getExtra(REGISTRY_STATE))) return;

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
        }
        container.putExtra(REGISTRY_STATE, state);
    }

    /** Only for the first start: after that the file belongs to the game and the player. */
    private static void writeOptions(Container container) {
        File file = new File(container.getUserDir(), APP_DATA + "/" + OptionsIni.FILE);
        if (file.isFile()) return;
        file.getParentFile().mkdirs();
        String[] size = Container.DEFAULT_SCREEN_SIZE.split("x");
        FileUtils.writeString(file, OptionsIni.defaults(Integer.parseInt(size[0]), Integer.parseInt(size[1])).toString());
    }

    private File writeShortcut(Container container) {
        File file = new File(container.getUserDir(), "Desktop/" + TITLE + ".desktop");
        if (!file.isFile()) FileUtils.writeString(file, StartCommand.shortcut(TITLE));

        Shortcut shortcut = new Shortcut(container, file);
        shortcut.putExtra("execArgs", StartCommand.ARGUMENTS);
        int layout = ControllerLayout.apply(activity);
        if (!ControllerLayout.exists(activity, shortcut.getExtra("controlsProfile"))) {
            shortcut.putExtra("controlsProfile", String.valueOf(layout));
        }
        shortcut.saveData();
        return file;
    }
}
