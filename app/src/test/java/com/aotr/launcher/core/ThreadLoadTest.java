package com.aotr.launcher.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.List;

public class ThreadLoadTest {
    private static String line(int id, String name, int user, int system, int core) {
        return id + " (" + name + ") S 4050 4099 0 0 -1 1077952832 210 0 0 0 " + user + " " + system + " 0 0 20 0 1 0 5532 "
               + "4405190656 12345 18446744073709551615 1 1 0 0 0 0 4612 0 1073775864 0 0 0 17 " + core + " 0 0 0 0 0 0 0 0 0 0 0 0 0";
    }

    @Test
    public void tellsHowBusyThreadsAre() {
        ThreadLoad.Meter meter = new ThreadLoad.Meter();
        assertTrue(meter.update(Arrays.asList(line(10, "game.dat", 500, 20, 3), line(11, "dxvk-cs", 100, 0, 4)), 1000000000L).isEmpty());
        List<ThreadLoad> loads = meter.update(Arrays.asList(
            line(11, "dxvk-cs", 120, 5, 4), line(10, "game.dat", 590, 25, 7), line(12, "a (new) one", 50, 0, 0), line(13, "x", 1, 0, 0), "nonsense"), 2000000000L);
        assertEquals("[game.dat 95%, dxvk-cs 25%]", loads.toString());
        assertEquals(7, loads.get(0).core);
        assertEquals(10, loads.get(0).id);
        loads = meter.update(Arrays.asList(line(10, "game.dat", 590, 25, 7), line(12, "a (new) one", 60, 0, 0)), 2500000000L);
        assertEquals("[a (new) one 20%]", loads.toString());
    }
}
