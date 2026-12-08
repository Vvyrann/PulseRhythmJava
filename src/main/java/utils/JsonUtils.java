package utils;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;

/** Gson helpers with atomic writes (temp file + move) so a crash never leaves half a save. */
public final class JsonUtils {
    private JsonUtils() {}

    public static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();

    public static <T> T read(Path file, Class<T> type) throws IOException, JsonParseException {
        try (Reader r = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
            T value = GSON.fromJson(r, type);
            if (value == null) throw new JsonParseException("file is empty");
            return value;
        }
    }

    public static <T> T fromString(String json, Class<T> type) throws JsonParseException {
        T value = GSON.fromJson(json, type);
        if (value == null) throw new JsonParseException("empty JSON");
        return value;
    }

    public static void write(Path file, Object value) throws IOException {
        write(file, value, true);
    }

    public static void write(Path file, Object value, boolean pretty) throws IOException {
        Path dir = file.toAbsolutePath().getParent();
        Files.createDirectories(dir);
        Path tmp = Files.createTempFile(dir, file.getFileName().toString(), ".tmp");
        try {
            Files.writeString(tmp, (pretty ? GSON : COMPACT).toJson(value), StandardCharsets.UTF_8);
            try {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (java.nio.file.AtomicMoveNotSupportedException e) {
                Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(tmp);
        }
    }
}
