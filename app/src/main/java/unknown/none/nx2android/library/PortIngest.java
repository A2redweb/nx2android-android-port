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
        Report r = new Report();
        if (apk != null && apk.isFile() && apk.getName().toLowerCase(java.util.Locale.ROOT).endsWith(".apk")) ingestOne(apk, r);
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
        try {
            ApkInfo info = reader.read(apk);
            if (info == null || info.packageName == null || info.packageName.trim().isEmpty()) { r.skipped++; return; }
            String sha = LibraryStore.sha256(apk);
            if (manager.hasSha(sha)) { r.alreadyPresent++; return; }
            String id = "g" + sha;
            String filename = apk.getName();
            String title = info.title != null && !info.title.trim().isEmpty() ? info.title : filename.substring(0, filename.length() - 4);
            LibraryManager.AddResult res = manager.addFromPortOutput(apk, id, title, info.packageName,
                    info.versionName == null ? "" : info.versionName,
                    info.versionCode == null ? "" : info.versionCode);
            if (res.added) r.added++; else r.skipped++;
        } catch (Exception e) {
            // Library ingestion is best-effort and must never fail a completed port.
            r.skipped++;
        }
    }
}
