import com.aotr.launcher.core.InnoSetup;
import com.aotr.launcher.core.InstallPlan;
import com.aotr.launcher.core.NativeLzma;
import com.aotr.launcher.core.RegistryValue;
import com.aotr.launcher.core.SetupUnpacker;

import java.io.File;

/**
 * Unpacks an installer made with Inno Setup on a computer, with the same code as the app. Needs the
 * classes in com.aotr.launcher.core, XZ for Java and Commons Compress. See .github/workflows/installers.yml.
 *
 *   java -cp ... UnpackInstaller installer.exe folder
 *
 * With -Djava.library.path=... it uses the decoder in C, if libaotr.so is there.
 */
public class UnpackInstaller {
    public static void main(String[] args) throws Exception {
        long start = System.nanoTime();
        InnoSetup setup = new InnoSetup(new File(args[0]));
        InstallPlan plan = new InstallPlan(setup);
        System.out.printf("Inno Setup %s, %s, %s %s: %d files, %d bytes, %d chunks, read in %.1f s%n", setup.version, setup.compression,
                          setup.appName, setup.appVersion, plan.files, plan.size, plan.chunks.size(), (System.nanoTime() - start) / 1e9);
        for (String note : plan.notes) System.out.println("  " + note);
        for (String missing : plan.missing) System.out.println("  missing: " + missing);
        for (RegistryValue value : plan.registry) System.out.println("  registry: " + value);
        if (args.length < 2) return;

        SetupUnpacker.Lzma lzma = SetupUnpacker.LZMA_IN_JAVA;
        if (new File(System.getProperty("java.library.path"), System.mapLibraryName("aotr")).isFile()) {
            lzma = (packed, version2, properties, dictionarySize) -> new NativeLzma(packed, properties, dictionarySize);
            System.out.println("  with the decoder in C");
        }
        start = System.nanoTime();
        long[] last = {0};
        SetupUnpacker.unpack(setup, plan, new File(args[1]), lzma, Runtime.getRuntime().availableProcessors(), (done) -> {
            last[0] = done;
            return true;
        });
        double seconds = (System.nanoTime() - start) / 1e9;
        System.out.printf("  unpacked in %.1f s, %.0f MB/s%n", seconds, plan.size / 1e6 / seconds);
        if (last[0] != plan.size) throw new IllegalStateException("The progress ended at " + last[0]);
    }
}
