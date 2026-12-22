package unknown.none.nx2android.library;

import java.io.File;
import java.io.IOException;

/**
 * Pulls finished APKs from the porter's output folder into the library.
 * Runs when the library opens and after a port completes. It never moves or deletes anything
 * in the output folder, and it skips APKs already in the library (matched by SHA-256).
 */
public final class PortIngest {
    public static final class Report {
        public int added;
        public int alreadyPresent;
        public int skipped;
    }

    private static final int MAX_DEPTH = 4;

    private final LibraryManager manager;
    private final ApkInfoReader reader;

    public PortIngest(LibraryManager manager, ApkInfoReader reader) {
        this.manager = manager;
        this.reader = reader;
    }

    public Report scan(File outputDir) {
        Report r = new Report();
        if (outputDir != null && outputDir.isDirectory()) walk(outputDir, 0, r);
        return r;
    }

    /** Ingest one known completed APK without scanning unrelated output files. */
    public Report ingest(File apk) {
        return ingest(apk, null, null);
    }

    /**
     * Ingest a completed port with metadata supplied by the porter as a fallback.
     * Some Android builds cannot read every generated APK's archive metadata even
     * though the APK itself is valid. The porter already knows the package name.
     */
    public Report ingest(File apk, String fallbackTitle, String fallbackPackage) {
        Report r = new Report();
        if (apk != null && apk.isFile() && apk.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".apk"))
            ingestOne(apk, r, fallbackTitle, fallbackPackage);
        else r.skipped++;
        return r;
    }

    private void walk(File dir, int depth, Report r) {
        File[] kids = dir.listFiles();
        if (kids == null) return;
        for (File f : kids) {
            if (f.isDirectory() && depth < MAX_DEPTH) walk(f, depth + 1, r);
            else if (f.isFile() && f.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".apk")) ingestOne(f, r);
        }
    }

    private void ingestOne(File apk, Report r) {
        ingestOne(apk, r, null, null);
    }

    private void ingestOne(File apk, Report r, String fallbackTitle, String fallbackPackage) {
        try {
            ApkInfo info = reader.read(apk);
            String packageName = info == null ? "" : info.packageName;
            if (packageName == null || packageName.trim().isEmpty()) packageName = fallbackPackage;
            if (packageName == null || packageName.trim().isEmpty()) { r.skipped++; return; }
            String sha = LibraryStore.sha256(apk);
            if (manager.hasSha(sha)) { r.alreadyPresent++; return; }
            String id = "g" + sha;
            String filename = apk.getName();
            String derivedTitle = filename.substring(0, filename.length() - 4);
            String title = info != null && info.title != null && !info.title.trim().isEmpty()
                    ? info.title : (fallbackTitle == null || fallbackTitle.trim().isEmpty() ? derivedTitle : fallbackTitle);
            LibraryManager.AddResult res = manager.addFromPortOutput(apk, id, title, packageName,
                    info == null || info.versionName == null ? "" : info.versionName,
                    info == null || info.versionCode == null ? "" : info.versionCode);
            if (res.added) r.added++; else r.skipped++;
        } catch (Exception e) {
            // Library ingestion is best-effort and must never fail a completed port.
            r.skipped++;
        }
    }
}
