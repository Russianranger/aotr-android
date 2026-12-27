package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.io.File;

public class StoragePathTest {
    private static final File PRIMARY = new File("/storage/emulated/0");

    @Test
    public void findsFoldersOnTheDeviceAndOnAnSdCard() {
        assertEquals(new File("/storage/emulated/0/Games/AotR"), StoragePath.fromDocumentId("primary:Games/AotR", PRIMARY));
        assertEquals(PRIMARY, StoragePath.fromDocumentId("primary:", PRIMARY));
        assertEquals(new File("/storage/1A2B-3C4D/AotR"), StoragePath.fromDocumentId("1A2B-3C4D:AotR", PRIMARY));
        assertEquals(new File("/storage/emulated/0/Download/x"), StoragePath.fromDocumentId("raw:/storage/emulated/0/Download/x", PRIMARY));
    }

    @Test
    public void refusesPlacesThatAreNotStorage() {
        assertNull(StoragePath.fromDocumentId(null, PRIMARY));
        assertNull(StoragePath.fromDocumentId("msd:1234", PRIMARY));
        assertNull(StoragePath.fromDocumentId("nothing", PRIMARY));
    }
}
