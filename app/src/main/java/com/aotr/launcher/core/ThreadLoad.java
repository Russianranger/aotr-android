package com.aotr.launcher.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** How busy a program's thread is, from what Linux tells in /proc/(program)/task/(thread)/stat. */
public final class ThreadLoad {
    public final int id;
    public final String name;
    /** In percent of the time. A thread can't be busier than one processor core. */
    public final int percent;
    /** The core that it ran on last. */
    public final int core;

    private ThreadLoad(int id, String name, int percent, int core) {
        this.id = id;
        this.name = name;
        this.percent = percent;
        this.core = core;
    }

    @Override
    public String toString() {
        return name + " " + percent + "%";
    }

    /** Compares one look at all threads with the one before. */
    public static final class Meter {
        /** Linux counts the time in hundredths of a second, on every Android device. */
        private static final long TICK_NANOS = 10000000;

        private Map<Integer, Long> lastTicks = new HashMap<>();
        private long lastTime;

        /** Takes the line of each thread. Returns the threads that did something since the last call, the busiest first. */
        public List<ThreadLoad> update(Collection<String> lines, long now) {
            List<ThreadLoad> loads = new ArrayList<>();
            Map<Integer, Long> ticks = new HashMap<>();
            long elapsed = now - lastTime;
            for (String line : lines) {
                // The name is in brackets, and can hold spaces and brackets itself
                int nameStart = line.indexOf('('), nameEnd = line.lastIndexOf(')');
                if (nameStart < 2 || nameEnd < nameStart) continue;
                String[] values = line.substring(nameEnd + 1).trim().split(" ");
                if (values.length < 37) continue;
                int id = Integer.parseInt(line.substring(0, nameStart).trim());
                long total = Long.parseLong(values[11]) + Long.parseLong(values[12]);
                ticks.put(id, total);
                Long before = lastTicks.get(id);
                if (before == null || total <= before || elapsed <= 0) continue;
                int percent = (int)Math.min(100, Math.round((total - before) * TICK_NANOS * 100.0 / elapsed));
                loads.add(new ThreadLoad(id, line.substring(nameStart + 1, nameEnd), percent, Integer.parseInt(values[36])));
            }
            lastTicks = ticks;
            lastTime = now;
            loads.sort((a, b) -> b.percent - a.percent);
            return loads;
        }
    }
}
