package storage;

import models.Song;

import java.awt.Color;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

public class SongStorage {
    private final Path file;

    public SongStorage() {
        this(Path.of("data", "songs.csv"));
    }

    public SongStorage(Path file) {
        this.file = file;
    }

    public List<Song> load() throws IOException {
        List<Song> songs = new ArrayList<>();
        if (!Files.exists(file)) return songs;
        int lineNumber = 0;
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            lineNumber++;
            if (line.isBlank()) continue;
            try {
                String[] fields = line.split(",", -1);
                if (fields.length != 10) throw new IllegalArgumentException("Expected 10 fields");
                Song song = new Song(decode(fields[0]), decode(fields[1]), decode(fields[2]),
                        decode(fields[3]), Integer.parseInt(fields[4]),
                        new Color(Integer.parseInt(fields[5]), true),
                        new Color(Integer.parseInt(fields[6]), true), decode(fields[7]));
                song.setExtremeUnlocked(Boolean.parseBoolean(fields[8]));
                // Field 9 reserves the record version for future migrations.
                songs.add(song);
            } catch (RuntimeException ex) {
                throw new IOException("Invalid song record at line " + lineNumber + " in " + file, ex);
            }
        }
        return songs;
    }

    public void save(List<Song> songs) throws IOException {
        Path parent = file.toAbsolutePath().getParent();
        if (parent != null) Files.createDirectories(parent);
        List<String> lines = new ArrayList<>();
        for (Song song : songs) {
            if (song.getAudioPath() == null) continue;
            lines.add(String.join(",", encode(song.getTitle()), encode(song.getArtist()),
                    encode(song.getDuration()), encode(song.getDifficultyRange()),
                    Integer.toString(song.getBpm()), Integer.toString(song.getPrimaryColor().getRGB()),
                    Integer.toString(song.getSecondaryColor().getRGB()), encode(song.getAudioPath()),
                    Boolean.toString(song.isExtremeUnlocked()), "1"));
        }
        Files.write(file, lines, StandardCharsets.UTF_8);
    }

    private static String encode(String value) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(
                (value == null ? "" : value).getBytes(StandardCharsets.UTF_8));
    }

    private static String decode(String value) {
        String decoded = new String(Base64.getUrlDecoder().decode(value), StandardCharsets.UTF_8);
        return decoded.isEmpty() ? null : decoded;
    }
}
