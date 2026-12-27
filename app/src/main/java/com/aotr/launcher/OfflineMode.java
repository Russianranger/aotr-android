package com.aotr.launcher;

import android.content.Context;

import com.winlator.core.FileUtils;
import com.winlator.xenvironment.RootFS;

import java.io.File;

/**
 * The offline switch. Windows programs see a device without a network adapter, and can't look up
 * any server. A program that already knows a server's number could still reach it.
 */
public final class OfflineMode {
    private static final String ONLINE_SERVERS = "nameserver 8.8.8.8\nnameserver 8.8.4.4\n";
    private static final String NO_SERVERS = "nameserver 127.0.0.1\n";

    private OfflineMode() {}

    /** Called each time a Windows session starts. Returns true if it should stay offline. */
    public static boolean apply(Context context, RootFS rootFS) {
        boolean offline = new LauncherSettings(context).isOffline();
        FileUtils.writeString(new File(rootFS.getRootDir(), "etc/resolv.conf"), offline ? NO_SERVERS : ONLINE_SERVERS);
        return offline;
    }
}
