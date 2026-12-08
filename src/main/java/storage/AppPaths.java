package storage;

import java.nio.file.Path;
import java.nio.file.Paths;

/** Where the app keeps its data (settings, save, imported songs). */
public final class AppPaths {
    private AppPaths() {}

    /**
     * Override with -Dpulse.data=DIR or env PULSE_DATA_DIR. Defaults:
     * Windows %APPDATA%\PulseRhythm, macOS ~/Library/Application Support/PulseRhythm,
     * elsewhere $XDG_DATA_HOME or ~/.local/share/pulse-rhythm.
     */
    public static Path dataDir() {
        String override = System.getProperty("pulse.data");
        if (override == null || override.isBlank()) override = System.getenv("PULSE_DATA_DIR");
        if (override != null && !override.isBlank()) return Paths.get(override);

        String os = System.getProperty("os.name", "").toLowerCase();
        String home = System.getProperty("user.home", ".");
        if (os.contains("win")) {
            String appdata = System.getenv("APPDATA");
            return Paths.get(appdata != null ? appdata : home, "PulseRhythm");
        }
        if (os.contains("mac")) return Paths.get(home, "Library", "Application Support", "PulseRhythm");
        String xdg = System.getenv("XDG_DATA_HOME");
        return xdg != null && !xdg.isBlank() ? Paths.get(xdg, "pulse-rhythm") : Paths.get(home, ".local", "share", "pulse-rhythm");
    }
}
