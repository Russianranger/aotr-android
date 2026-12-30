import com.aotr.launcher.core.GameFolder;
import com.aotr.launcher.core.GameInstaller;
import com.aotr.launcher.core.GameZip;
import com.aotr.launcher.core.InnoSetup;
import com.aotr.launcher.core.InstallPlan;
import com.aotr.launcher.core.RegistryValue;
import com.aotr.launcher.core.SetupUnpacker;

import java.io.File;
import java.io.IOException;
import java.util.Date;
import java.util.Locale;
import java.util.zip.ZipFile;

/**
 * Says whether the app could unpack an installer, from files that hold only the beginning of its data:
 * its ZIP, and a folder with its program and parts. See check_installer.py.
 */
public class CheckInstaller {
    private static int failures;

    private static void check(String name, boolean ok, Object detail) {
        if (!ok) failures++;
        System.out.println(ok ? "PASS  " + name : "FAIL  " + name + ": " + detail);
    }

    public static void main(String[] args) throws Exception {
        try (ZipFile opened = GameZip.open(new File(args[0]))) {
            GameZip zip = GameZip.inspect(opened);
            check("The app recognizes the installer in the ZIP", zip.kind == GameZip.Kind.INSTALLER, zip.kind);
            System.out.println("      It unpacks " + zip.unpackedSize + " bytes from it");
        }

        File program = GameFolder.inspect(new File(args[1])).installer;
        check("The app finds the installer in the folder", program != null, args[1]);
        if (program == null) System.exit(1);
        GameInstaller installer = new GameInstaller(program);
        check("All parts are there", installer.badParts.isEmpty(), installer.badParts);

        InnoSetup setup = new InnoSetup(program);
        InstallPlan plan = new InstallPlan(setup);
        System.out.printf("      Inno Setup %s, %s, %s %s: %d files, %d bytes, %d folders, %d chunks%n", setup.version, setup.compression,
                          setup.appName, setup.appVersion, plan.files, plan.size, plan.folders.size(), plan.chunks.size());
        check("The app can do all that the installer does", plan.missing.isEmpty(), plan.missing);
        for (String note : plan.notes) System.out.println("      " + note);
        // Without the values, because some are serial numbers
        for (RegistryValue value : plan.registry) System.out.println("      Registry: " + value.toString().replaceAll("[0-9A-Za-z]{16,}", "(number)"));
        for (InstallPlan.Chunk chunk : plan.chunks) for (InstallPlan.Item item : chunk.items) {
            String path = item.paths.get(0).toLowerCase(Locale.ENGLISH);
            if (path.matches(".*\\.(exe|dll|asi)|[^/]*|(rotwk|aotr)/[^/]*\\.(dat|ini|cfg)")) {
                System.out.println("      " + item.paths + ": " + item.location.size + " bytes, " + new Date(item.location.timeInMillis()));
            }
        }

        // The data ends early, so this has to fail at some point. Each file before that was compared with its checksum
        File game = new File(args[2]);
        String end = "nothing was missing";
        try {
            SetupUnpacker.unpack(setup, plan, game, SetupUnpacker.LZMA_IN_JAVA, 2, (done) -> true);
        }
        catch (IOException e) {
            end = e.getMessage();
        }
        int whole = 0;
        long bytes = 0;
        for (InstallPlan.Chunk chunk : plan.chunks) for (InstallPlan.Item item : chunk.items) {
            File file = new File(game, item.paths.get(0));
            if (item.location.size == 0 || !file.isFile() || file.length() != item.location.size) continue;
            whole++;
            bytes += file.length();
            if (whole <= 5) System.out.println("      Unpacked: " + item.paths.get(0) + ", " + file.length() + " bytes");
        }
        check("The app unpacks the first files, and their checksums match", whole > 0, end);
        System.out.println("      " + whole + " files with " + bytes + " bytes, until the downloaded data ended (" + end + ")");
        System.out.println(failures + " problems");
        System.exit(failures == 0 ? 0 : 1);
    }
}
