package game;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import models.ChartData;
import utils.JsonUtils;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/** Loads the built-in charts from the classpath (assets/beatmaps/manifest.json + per-song JSON). */
public final class BeatmapLoader {
    public static final String MANIFEST = "/assets/beatmaps/manifest.json";

    /** One manifest row. */
    public record Entry(String id, String title, String artist, String difficulty, double bpm, double length, String chart) {}

    private final Map<String, Entry> entries = new LinkedHashMap<>();

    public BeatmapLoader() throws IOException {
        try (InputStream in = BeatmapLoader.class.getResourceAsStream(MANIFEST)) {
            if (in == null) throw new IOException("Missing resource " + MANIFEST);
            JsonObject root = com.google.gson.JsonParser.parseReader(new InputStreamReader(in, StandardCharsets.UTF_8)).getAsJsonObject();
            JsonArray songs = root.getAsJsonArray("songs");
            for (JsonElement el : songs) {
                JsonObject o = el.getAsJsonObject();
                Entry e = new Entry(o.get("id").getAsString(), o.get("title").getAsString(), o.get("artist").getAsString(),
                        o.has("difficulty") ? o.get("difficulty").getAsString() : "",
                        o.has("bpm") ? o.get("bpm").getAsDouble() : 120,
                        o.has("length") ? o.get("length").getAsDouble() : 0,
                        o.get("chart").getAsString());
                entries.put(e.id(), e);
            }
        } catch (com.google.gson.JsonParseException | IllegalStateException | NullPointerException e) {
            throw new IOException("Built-in song manifest is invalid: " + e.getMessage(), e);
        }
    }

    public Iterable<Entry> entries() { return entries.values(); }

    public Entry entry(String id) { return entries.get(id); }

    public Beatmap load(String songId) throws IOException {
        Entry e = entries.get(songId);
        if (e == null) throw new IOException("Unknown built-in song: " + songId);
        try (InputStream in = BeatmapLoader.class.getResourceAsStream("/" + e.chart())) {
            if (in == null) throw new IOException("Missing chart resource " + e.chart());
            ChartData raw = JsonUtils.GSON.fromJson(new InputStreamReader(in, StandardCharsets.UTF_8), ChartData.class);
            if (raw == null) throw new IOException("Chart " + e.chart() + " is empty");
            if (raw.id == null) raw.id = e.id();
            if (raw.title == null) raw.title = e.title();
            if (raw.artist == null) raw.artist = e.artist();
            if (raw.difficulty == null) raw.difficulty = e.difficulty();
            if (raw.length <= 0) raw.length = e.length();
            return new Beatmap(raw);
        } catch (com.google.gson.JsonParseException ex) {
            throw new IOException("Chart " + e.chart() + " is corrupted: " + ex.getMessage(), ex);
        }
    }
}
