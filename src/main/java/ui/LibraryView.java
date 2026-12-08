package ui;

import models.PlayerStats;
import models.SongGroup;
import storage.SongLibrary;
import storage.StorageManager;

import java.text.Collator;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Song Select pipeline: search -> filter pill -> sort (port of UIManager._applyLibraryPipeline). */
public final class LibraryView {
    private LibraryView() {}

    public enum Filter {
        ALL("All"), FAVORITES("Favorites"), BUILT_IN("Built-in"), IMPORTED("Imported"), UNPLAYED("Unplayed");
        public final String label;
        Filter(String l) { label = l; }
    }

    public enum Sort {
        TITLE("Title (A-Z)"), DIFFICULTY("Difficulty (Easy to Expert)"), BPM_ASC("BPM (low to high)"),
        BPM_DESC("BPM (high to low)"), SCORE("Best score");
        public final String label;
        Sort(String l) { label = l; }
        @Override public String toString() { return label; }
    }

    private static final double UNKNOWN_RANK = 1.5;

    public static double labelRank(String label) {
        if (label == null || label.isBlank()) return UNKNOWN_RANK;
        return switch (label.toLowerCase(Locale.ROOT)) {
            case "easy" -> 0; case "normal", "medium" -> 1; case "hard" -> 2; case "insane" -> 3; case "expert" -> 4;
            default -> UNKNOWN_RANK;
        };
    }

    public static PlayerStats.SongRecord bestRecord(SongGroup g, StorageManager storage) {
        PlayerStats.SongRecord best = null;
        for (SongGroup.Diff d : g.difficulties) {
            PlayerStats.SongRecord r = storage.record(d.id());
            if (r != null && (best == null || r.bestScore > best.bestScore)) best = r;
        }
        return best;
    }

    public static double groupBpm(SongGroup g) {
        double sum = 0; int n = 0;
        for (SongGroup.Diff d : g.difficulties) if (Double.isFinite(d.bpm())) { sum += d.bpm(); n++; }
        return n == 0 ? 0 : sum / n;
    }

    public static double difficultyRank(SongGroup g) {
        double m = Double.MAX_VALUE;
        for (SongGroup.Diff d : g.difficulties) m = Math.min(m, labelRank(d.label()));
        return m == Double.MAX_VALUE ? UNKNOWN_RANK : m;
    }

    public static List<SongGroup> apply(List<SongGroup> all, String query, Filter filter, Sort sort, StorageManager storage) {
        List<SongGroup> out = new ArrayList<>(SongLibrary.filterGroups(all, query));
        out.removeIf(g -> switch (filter) {
            case FAVORITES -> !storage.isFavorite(g.id);
            case BUILT_IN -> g.imported;
            case IMPORTED -> !g.imported;
            case UNPLAYED -> bestRecord(g, storage) != null;
            default -> false;
        });
        Collator c = Collator.getInstance();
        c.setStrength(Collator.PRIMARY);
        java.util.Comparator<SongGroup> byTitle = (a, b) -> {
            int t = c.compare(a.title == null ? "" : a.title, b.title == null ? "" : b.title);
            return t != 0 ? t : c.compare(a.artist == null ? "" : a.artist, b.artist == null ? "" : b.artist);
        };
        switch (sort) {
            case DIFFICULTY -> out.sort(java.util.Comparator.comparingDouble(LibraryView::difficultyRank).thenComparing(byTitle));
            case BPM_ASC -> out.sort(java.util.Comparator.comparingDouble(LibraryView::groupBpm).thenComparing(byTitle));
            case BPM_DESC -> out.sort(java.util.Comparator.comparingDouble((SongGroup g) -> -groupBpm(g)).thenComparing(byTitle));
            case SCORE -> out.sort((a, b) -> {
                PlayerStats.SongRecord ra = bestRecord(a, storage), rb = bestRecord(b, storage);
                double sa = ra == null ? Double.NEGATIVE_INFINITY : ra.bestScore, sb = rb == null ? Double.NEGATIVE_INFINITY : rb.bestScore;
                if (sa != sb) return Double.compare(sb, sa);
                double aa = ra == null ? Double.NEGATIVE_INFINITY : ra.bestAccuracy, ab = rb == null ? Double.NEGATIVE_INFINITY : rb.bestAccuracy;
                if (aa != ab) return Double.compare(ab, aa);
                return byTitle.compare(a, b);
            });
            default -> out.sort(byTitle);
        }
        return out;
    }
}
