package audio;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

/**
 * Decodes WAV / MP3 / OGG into the engine's 44.1 kHz stereo 16-bit format.
 *
 * Strategy: (1) Java Sound's AudioSystem - WAV natively, MP3 and Ogg Vorbis through
 * the mp3spi/vorbisspi service providers declared in the pom; (2) if no provider
 * can read the file, an installed `ffmpeg` is used as a last resort. If both fail the
 * caller gets an IOException with a readable message - formats are never silently dropped.
 */
public final class AudioDecoder {
    private AudioDecoder() {}

    public static PcmBuffer decode(Path file) throws IOException {
        IOException javaSoundError = null;
        try {
            return decodeWithJavaSound(file);
        } catch (Exception e) {
            javaSoundError = new IOException(e.getMessage() == null ? e.toString() : e.getMessage(), e);
        }
        try {
            return decodeWithFfmpeg(file);
        } catch (IOException ffmpegError) {
            String name = file.getFileName().toString();
            throw new IOException("Couldn't decode \"" + name + "\". Java Sound could not read it ("
                    + javaSoundError.getMessage() + ") and ffmpeg was not available as a fallback ("
                    + ffmpegError.getMessage() + "). Supported formats: WAV, and MP3/OGG when the bundled "
                    + "decoder libraries are present.", javaSoundError);
        }
    }

    /** Decodes a classpath resource (e.g. the menu theme). */
    public static PcmBuffer decodeResource(String resource) throws IOException {
        String ext = resource.contains(".") ? resource.substring(resource.lastIndexOf('.')) : ".bin";
        Path tmp = Files.createTempFile("pulse-res-", ext);
        try (InputStream in = AudioDecoder.class.getResourceAsStream(resource)) {
            if (in == null) throw new IOException("Missing resource " + resource);
            Files.copy(in, tmp, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            return decode(tmp);
        } finally {
            try { Files.deleteIfExists(tmp); } catch (IOException ignored) { }
        }
    }

    private static PcmBuffer decodeWithJavaSound(Path file) throws Exception {
        try (AudioInputStream raw = AudioSystem.getAudioInputStream(file.toFile())) {
            AudioFormat base = raw.getFormat();
            int channels = Math.max(1, base.getChannels());
            float rate = base.getSampleRate() > 0 ? base.getSampleRate() : PcmBuffer.RATE;
            AudioFormat target = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED, rate, 16, channels,
                    channels * 2, rate, false);
            try (AudioInputStream pcm = AudioSystem.getAudioInputStream(target, raw)) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream(1 << 20);
                byte[] buf = new byte[1 << 16];
                int n;
                while ((n = pcm.read(buf)) > 0) bos.write(buf, 0, n);
                return fromPcm16(bos.toByteArray(), channels, rate);
            }
        }
    }

    private static PcmBuffer decodeWithFfmpeg(Path file) throws IOException {
        Process p;
        try {
            p = new ProcessBuilder("ffmpeg", "-v", "error", "-i", file.toAbsolutePath().toString(),
                    "-f", "s16le", "-ac", "2", "-ar", String.valueOf(PcmBuffer.RATE), "-")
                    .redirectError(ProcessBuilder.Redirect.DISCARD).start();
        } catch (IOException e) {
            throw new IOException("ffmpeg not found");
        }
        byte[] bytes;
        try (InputStream in = p.getInputStream()) {
            bytes = in.readAllBytes();
        }
        try {
            if (!p.waitFor(30, TimeUnit.SECONDS)) p.destroyForcibly();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        if (bytes.length < 4) throw new IOException("ffmpeg produced no audio");
        return fromPcm16(bytes, 2, PcmBuffer.RATE);
    }

    /** little-endian 16-bit interleaved PCM -> stereo @ 44.1 kHz (upmix + linear resample). */
    static PcmBuffer fromPcm16(byte[] bytes, int channels, float rate) {
        int frames = bytes.length / (2 * channels);
        short[] st = new short[frames * 2];
        for (int i = 0; i < frames; i++) {
            int base = i * channels * 2;
            short l = (short) ((bytes[base] & 0xFF) | (bytes[base + 1] << 8));
            short r = l;
            if (channels >= 2) r = (short) ((bytes[base + 2] & 0xFF) | (bytes[base + 3] << 8));
            st[2 * i] = l;
            st[2 * i + 1] = r;
        }
        if (Math.abs(rate - PcmBuffer.RATE) < 0.5f) return new PcmBuffer(st);
        return new PcmBuffer(resample(st, rate));
    }

    static short[] resample(short[] stereo, double fromRate) {
        int inFrames = stereo.length / 2;
        int outFrames = (int) Math.floor(inFrames * (PcmBuffer.RATE / fromRate));
        short[] out = new short[outFrames * 2];
        double step = fromRate / PcmBuffer.RATE;
        for (int i = 0; i < outFrames; i++) {
            double pos = i * step;
            int p0 = (int) pos;
            int p1 = Math.min(p0 + 1, inFrames - 1);
            double f = pos - p0;
            out[2 * i] = (short) Math.round(stereo[2 * p0] * (1 - f) + stereo[2 * p1] * f);
            out[2 * i + 1] = (short) Math.round(stereo[2 * p0 + 1] * (1 - f) + stereo[2 * p1 + 1] * f);
        }
        return out;
    }
}
