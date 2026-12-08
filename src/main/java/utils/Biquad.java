package utils;

/**
 * Biquad filter with the exact coefficient formulas of the Web Audio API's
 * BiquadFilterNode (so the AutoMapper's analysis matches the original):
 * lowpass/highpass take Q in decibels, bandpass takes a linear Q.
 */
public final class Biquad {
    private double b0, b1, b2, a1, a2;
    private double x1, x2, y1, y2;

    private void set(double b0, double b1, double b2, double a0, double a1, double a2) {
        this.b0 = b0 / a0;
        this.b1 = b1 / a0;
        this.b2 = b2 / a0;
        this.a1 = a1 / a0;
        this.a2 = a2 / a0;
    }

    public static Biquad lowpass(double sampleRate, double freq, double qDb) {
        Biquad f = new Biquad();
        double w0 = 2 * Math.PI * freq / sampleRate;
        double cos = Math.cos(w0);
        double alpha = Math.sin(w0) / (2 * Math.pow(10, qDb / 20));
        f.set((1 - cos) / 2, 1 - cos, (1 - cos) / 2, 1 + alpha, -2 * cos, 1 - alpha);
        return f;
    }

    public static Biquad highpass(double sampleRate, double freq, double qDb) {
        Biquad f = new Biquad();
        double w0 = 2 * Math.PI * freq / sampleRate;
        double cos = Math.cos(w0);
        double alpha = Math.sin(w0) / (2 * Math.pow(10, qDb / 20));
        f.set((1 + cos) / 2, -(1 + cos), (1 + cos) / 2, 1 + alpha, -2 * cos, 1 - alpha);
        return f;
    }

    public static Biquad bandpass(double sampleRate, double freq, double q) {
        Biquad f = new Biquad();
        double w0 = 2 * Math.PI * freq / sampleRate;
        double cos = Math.cos(w0);
        double alpha = Math.sin(w0) / (2 * q);
        f.set(alpha, 0, -alpha, 1 + alpha, -2 * cos, 1 - alpha);
        return f;
    }

    public double process(double x) {
        double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
        x2 = x1;
        x1 = x;
        y2 = y1;
        y1 = y;
        return y;
    }
}
