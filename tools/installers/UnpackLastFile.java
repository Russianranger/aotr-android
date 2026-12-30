import com.aotr.launcher.core.InnoSetup;
import com.aotr.launcher.core.InstallPlan;
import com.aotr.launcher.core.SetupUnpacker;

import org.tukaani.xz.LZMA2InputStream;

import java.io.BufferedInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Unpacks a file at the end of an installer's data without the data before it. That works because LZMA2
 * is packed in blocks that don't need each other. See fetch_last_file.py, which looks for such a block.
 *
 *   java -cp ... UnpackLastFile installer.exe
 *   java -cp ... UnpackLastFile installer.exe AotR_Launcher.exe
 *   java -cp ... UnpackLastFile installer.exe AotR_Launcher.exe blocks.bin 27600000000 folder
 *
 * The first way lists all files, and the second one says where this one is. The third one takes the packed data
 * from the start of a block on, and the place of that block in the unpacked data. The app's own code does the
 * rest, with the checksum. It also unpacks what comes after that file, but nothing from the game's own folders.
 */
public class UnpackLastFile {
    /** Stands in for everything before the block, which nobody looks at. */
    private static final class Nothing extends InputStream {
        private long left;
        private final InputStream next;

        Nothing(long length, InputStream next) {
            left = length;
            this.next = next;
        }

        @Override
        public int read() throws IOException {
            return left > 0 && left-- > 0 ? 0 : next.read();
        }

        @Override
        public int read(byte[] buffer, int offset, int count) throws IOException {
            if (left == 0) return next.read(buffer, offset, count);
            int skipped = (int)Math.min(left, count);
            left -= skipped;
            return skipped;
        }

        @Override
        public void close() throws IOException {
            next.close();
        }
    }

    public static void main(String[] args) throws Exception {
        InnoSetup setup = new InnoSetup(new File(args[0]));
        InstallPlan plan = new InstallPlan(setup);
        if (args.length == 1) {
            for (InstallPlan.Chunk chunk : plan.chunks) for (InstallPlan.Item item : chunk.items) for (String path : item.paths) {
                System.out.println(item.location.offset + " " + item.location.size + " " + path);
            }
            return;
        }
        InstallPlan.Chunk chunk = plan.chunks.get(plan.chunks.size() - 1);
        InnoSetup.Location start = chunk.start();
        long place = args.length == 2 ? Long.MAX_VALUE : Long.parseLong(args[3]);
        chunk.items.removeIf((item) -> !item.paths.contains(args[1])
                                       && (item.location.offset < place || item.paths.get(0).matches("(aotr|bfme2|rotwk)/.*")));
        if (setup.compression != InnoSetup.Compression.LZMA2 || chunk.items.isEmpty()) {
            System.out.println("FAIL  " + args[1] + " isn't in the last chunk of an installer with LZMA2");
            System.exit(1);
        }
        InnoSetup.Location file = chunk.items.get(0).location;
        if (args.length == 2) {
            long end = 0;
            for (InnoSetup.Location other : setup.locations) {
                if (other.firstSlice == start.firstSlice && other.chunkStart == start.chunkStart) end = Math.max(end, other.offset + other.size);
            }
            System.out.println(file.offset + " " + file.size + " " + end + " " + start.chunkStart + " " + start.chunkSize);
            return;
        }

        plan.chunks.subList(0, plan.chunks.size() - 1).clear();
        SetupUnpacker.unpack(setup, plan, new File(args[4]), (packed, properties) -> {
            // The same formula as in SetupUnpacker
            long dictionary = (2L | properties[0] & 1) << (properties[0] / 2 + 11);
            InputStream blocks = new BufferedInputStream(new FileInputStream(args[2]), 1 << 16);
            return new Nothing(place, new LZMA2InputStream(blocks, (int)dictionary));
        }, 2, (done) -> true);
    }
}
