package audio;

/** Decoded audio: interleaved 16-bit stereo at the engine rate (44.1 kHz). */
public final class PcmBuffer {
    public static final int RATE = 44100;

    public final short[] data;

    public PcmBuffer(short[] interleavedStereo) {
        this.data = interleavedStereo;
    }

    public int frames() { return data.length / 2; }

    public double duration() { return frames() / (double) RATE; }

    /** Builds a stereo buffer from mono floats in [-1, 1]. */
    public static PcmBuffer fromMono(float[] mono) {
        short[] d = new short[mono.length * 2];
        for (int i = 0; i < mono.length; i++) {
            float v = Math.max(-1f, Math.min(1f, mono[i]));
            short s = (short) Math.round(v * 32767f);
            d[2 * i] = s;
            d[2 * i + 1] = s;
        }
        return new PcmBuffer(d);
    }

    /** Mono mix (float) of both channels. */
    public float[] toMono() {
        int n = frames();
        float[] out = new float[n];
        for (int i = 0; i < n; i++) out[i] = (data[2 * i] + data[2 * i + 1]) / 65536f;
        return out;
    }
}
