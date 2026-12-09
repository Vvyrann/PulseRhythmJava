package game;

import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import java.io.ByteArrayOutputStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Extracts a beat grid and transient strengths from a decoded audio file. */
public final class AudioBeatAnalyzer {
    private static final double ENVELOPE_FRAME_MS = 10.0;

    private final double bpm;
    private final double periodFrames;
    private final double firstBeatFrame;
    private final double[] onsetStrength;
    private final long durationMs;

    private AudioBeatAnalyzer(double bpm, double periodFrames, double firstBeatFrame,
                              double[] onsetStrength, long durationMs) {
        this.bpm = bpm;
        this.periodFrames = periodFrames;
        this.firstBeatFrame = firstBeatFrame;
        this.onsetStrength = onsetStrength;
        this.durationMs = durationMs;
    }

    public static AudioBeatAnalyzer analyze(Path audioPath) throws Exception {
        try (AudioInputStream source = AudioSystem.getAudioInputStream(audioPath.toFile())) {
            float sampleRate = source.getFormat().getSampleRate();
            if (sampleRate <= 0 || !Float.isFinite(sampleRate)) sampleRate = 22_050f;
            int channels = Math.max(1, source.getFormat().getChannels());
            AudioFormat pcmFormat = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED,
                    sampleRate, 16, channels, channels * 2, sampleRate, false);
            try (AudioInputStream pcm = AudioSystem.getAudioInputStream(pcmFormat, source)) {
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[32_768];
                int read;
                while ((read = pcm.read(buffer)) != -1) output.write(buffer, 0, read);
                byte[] bytes = output.toByteArray();
                int windowFrames = Math.max(1, Math.round(sampleRate / 100f));
                int frameSize = channels * 2;
                int totalFrames = bytes.length / frameSize;
                int windows = (totalFrames + windowFrames - 1) / windowFrames;
                double[] rms = new double[windows];
                for (int window = 0; window < windows; window++) {
                    int first = window * windowFrames;
                    int last = Math.min(totalFrames, first + windowFrames);
                    double sum = 0;
                    for (int frame = first; frame < last; frame++) {
                        int index = frame * frameSize;
                        double value = 0;
                        for (int channel = 0; channel < channels; channel++) {
                            int channelIndex = index + channel * 2;
                            int sample = (bytes[channelIndex] & 0xff) | (bytes[channelIndex + 1] << 8);
                            if (sample > 32767) sample -= 65536;
                            value += sample / 32768.0;
                        }
                        value /= channels;
                        sum += value * value;
                    }
                    rms[window] = last > first ? Math.sqrt(sum / (last - first)) : 0;
                }

                double[] novelty = new double[rms.length];
                double mean = 0;
                for (int i = 1; i < rms.length; i++) {
                    novelty[i] = Math.max(0, rms[i] - rms[i - 1]);
                    mean += novelty[i];
                }
                mean /= Math.max(1, novelty.length - 1);
                for (int i = 0; i < novelty.length; i++) novelty[i] -= mean;

                int bestLag = 0;
                double bestScore = Double.NEGATIVE_INFINITY;
                for (double candidateBpm = 60; candidateBpm <= 180; candidateBpm += 0.5) {
                    int lag = (int) Math.round(6000.0 / candidateBpm);
                    double score = normalizedCorrelation(novelty, lag);
                    if (score > bestScore) {
                        bestScore = score;
                        bestLag = lag;
                    }
                }
                if (bestLag == 0) throw new IllegalArgumentException("Could not find a beat grid in " + audioPath);

                double phase = 0;
                double phaseScore = Double.NEGATIVE_INFINITY;
                for (double candidate = 0; candidate < bestLag; candidate += 0.25) {
                    double sum = 0;
                    int count = 0;
                    for (double position = candidate; position < novelty.length; position += bestLag) {
                        int frame = (int) Math.round(position);
                        if (frame < novelty.length) {
                            sum += Math.max(0, novelty[frame]);
                            count++;
                        }
                    }
                    double score = count == 0 ? 0 : sum / count;
                    if (score > phaseScore) {
                        phaseScore = score;
                        phase = candidate;
                    }
                }

                long duration = Math.round((double) totalFrames * 1000 / sampleRate);
                return new AudioBeatAnalyzer(6000.0 / bestLag, bestLag, phase, novelty, duration);
            }
        }
    }

    private static double normalizedCorrelation(double[] values, int lag) {
        if (lag <= 0 || lag >= values.length) return 0;
        double cross = 0;
        double left = 0;
        double right = 0;
        for (int i = lag; i < values.length; i++) {
            cross += values[i] * values[i - lag];
            left += values[i] * values[i];
            right += values[i - lag] * values[i - lag];
        }
        return cross / Math.sqrt(left * right + 1e-12);
    }

    public double getBpm() { return bpm; }
    public double getBeatPeriodMs() { return periodFrames * ENVELOPE_FRAME_MS; }
    public long getDurationMs() { return durationMs; }

    public double getOnsetStrength(long timeMs) {
        double frame = timeMs / ENVELOPE_FRAME_MS;
        int index = (int) Math.round(frame);
        double strongest = 0;
        for (int nearby = Math.max(0, index - 3); nearby <= Math.min(onsetStrength.length - 1, index + 3); nearby++) {
            strongest = Math.max(strongest, onsetStrength[nearby]);
        }
        return strongest;
    }

    public long getFirstBeatOffsetMs() {
        return Math.round(firstBeatFrame * ENVELOPE_FRAME_MS);
    }

    public double getOnsetQuantile(double quantile) {
        List<Double> values = new ArrayList<>();
        for (double strength : onsetStrength) {
            if (strength > 0) values.add(strength);
        }
        if (values.isEmpty()) return 0;
        values.sort(Double::compareTo);
        int index = (int) Math.floor(Math.max(0, Math.min(1, quantile)) * (values.size() - 1));
        return values.get(index);
    }

}
