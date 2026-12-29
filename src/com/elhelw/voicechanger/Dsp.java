package com.elhelw.voicechanger;

/**
 * Pure-Java voice DSP: pitch shifting (resample + WSOLA time stretch),
 * biquad filters, ring modulation, echo, reverb, tremolo, vibrato, drive.
 * No native code, no external libraries.
 */
public final class Dsp {

    public static final int SR = 32000;

    private Dsp() {}

    public static short[] apply(int preset, short[] in, double strength) {
        if (in == null || in.length < 256) return in == null ? new short[0] : in.clone();
        if (preset == 0) return finish(in.clone());
        double s = Math.max(0.35, Math.min(1.6, strength));
        short[] x = in;
        switch (preset) {
            case 1: // بنت
                x = pitchShift(x, 1.0 + 0.28 * s);
                x = filter(x, 120, 0, 0.7);
                break;
            case 2: // طفل
                x = pitchShift(x, 1.0 + 0.55 * s);
                x = filter(x, 200, 0, 0.7);
                break;
            case 3: // راجل تخين
                x = pitchShift(x, 1.0 - 0.20 * s);
                x = filter(x, 6500, 1, 0.7);
                break;
            case 4: // وحش
                x = pitchShift(x, 1.0 - 0.34 * s);
                x = filter(x, 3800, 1, 0.7);
                x = echo(x, 220, 0.30, 0.45);
                break;
            case 5: // روبوت
                x = ring(x, 62, 0.85);
                x = filter(x, 5200, 1, 0.7);
                break;
            case 6: // مكالمة
                x = band(x, 400, 3200);
                x = drive(x, 2.2);
                break;
            case 7: // راديو قديم
                x = band(x, 520, 2600);
                x = drive(x, 3.2);
                x = tremolo(x, 4.0, 0.18);
                break;
            case 8: // صدى
                x = echo(x, 180, 0.35, 0.50);
                break;
            case 9: // كهف
                x = reverb(x);
                break;
            case 10: // همس
                x = filter(x, 1700, 0, 0.7);
                x = tremolo(x, 6.0, 0.35);
                x = drive(x, 1.4);
                break;
            case 11: // فضائي
                x = pitchShift(x, 1.0 + 0.15 * s);
                x = vibrato(x, 5.5, 0.0035);
                x = echo(x, 140, 0.22, 0.35);
                break;
            default:
                break;
        }
        return finish(x);
    }

    // ---------------- pitch shift ----------------

    public static short[] pitchShift(short[] in, double ratio) {
        if (Math.abs(ratio - 1.0) < 0.01) return in.clone();
        short[] r = resample(in, ratio);
        return timeStretch(r, ratio, in.length);
    }

    static short[] resample(short[] in, double ratio) {
        int outLen = (int) Math.floor(in.length / ratio);
        if (outLen < 2) outLen = 2;
        short[] out = new short[outLen];
        for (int i = 0; i < outLen; i++) {
            double p = i * ratio;
            int i0 = (int) p;
            if (i0 >= in.length - 1) { out[i] = in[in.length - 1]; continue; }
            double f = p - i0;
            out[i] = (short) Math.round(in[i0] * (1.0 - f) + in[i0 + 1] * f);
        }
        return out;
    }

    /** WSOLA time stretch: output length ~= targetLen, pitch unchanged. */
    static short[] timeStretch(short[] in, double factor, int targetLen) {
        final int frame = 1024;
        final int hop = 512;
        final int search = 192;
        final int step = 4;
        if (in.length < frame + search + 2) return pad(in, targetLen);

        int outLen = Math.max(targetLen, hop * 2);
        int[] acc = new int[outLen + frame + 8];
        double[] win = new double[frame];
        for (int i = 0; i < frame; i++) win[i] = 0.5 - 0.5 * Math.cos(2.0 * Math.PI * i / frame);

        int inPos = 0;
        int outPos = 0;
        while (outPos + frame < acc.length && inPos + frame + search < in.length) {
            int best = 0;
            double bestC = -Double.MAX_VALUE;
            for (int d = -search; d <= search; d += step) {
                int cand = inPos + d;
                if (cand < 0 || cand + hop >= in.length) continue;
                double c = 0;
                for (int i = 0; i < hop; i += 2) c += (double) acc[outPos + i] * (double) in[cand + i];
                if (c > bestC) { bestC = c; best = d; }
            }
            int start = inPos + best;
            for (int i = 0; i < frame; i++) {
                acc[outPos + i] += (int) Math.round(in[start + i] * win[i]);
            }
            outPos += hop;
            int adv = (int) Math.round(hop / factor);
            if (adv < 1) adv = 1;
            inPos += adv;
        }
        short[] out = new short[outLen];
        int n = Math.min(outLen, outPos + hop);
        for (int i = 0; i < outLen; i++) out[i] = (short) clamp(acc[i]);
        if (n < outLen) {
            // keep tail quiet instead of leaving a hard cut
            for (int i = n; i < outLen; i++) out[i] = 0;
        }
        return out;
    }

    private static short[] pad(short[] in, int len) {
        short[] out = new short[Math.max(len, 2)];
        System.arraycopy(in, 0, out, 0, Math.min(in.length, out.length));
        return out;
    }

    // ---------------- filters ----------------

    static final class Biquad {
        double b0, b1, b2, a1, a2;
        double x1, x2, y1, y2;

        static Biquad lowpass(double f, double q) {
            double w0 = 2.0 * Math.PI * f / SR;
            double cos = Math.cos(w0);
            double alpha = Math.sin(w0) / (2.0 * q);
            double a0 = 1.0 + alpha;
            Biquad b = new Biquad();
            b.b0 = (1.0 - cos) / 2.0 / a0;
            b.b1 = (1.0 - cos) / a0;
            b.b2 = b.b0;
            b.a1 = -2.0 * cos / a0;
            b.a2 = (1.0 - alpha) / a0;
            return b;
        }

        static Biquad highpass(double f, double q) {
            double w0 = 2.0 * Math.PI * f / SR;
            double cos = Math.cos(w0);
            double alpha = Math.sin(w0) / (2.0 * q);
            double a0 = 1.0 + alpha;
            Biquad b = new Biquad();
            b.b0 = (1.0 + cos) / 2.0 / a0;
            b.b1 = -(1.0 + cos) / a0;
            b.b2 = b.b0;
            b.a1 = -2.0 * cos / a0;
            b.a2 = (1.0 - alpha) / a0;
            return b;
        }

        double process(double x) {
            double y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2;
            x2 = x1; x1 = x;
            y2 = y1; y1 = y;
            return y;
        }
    }

    /** mode 0 = highpass, 1 = lowpass */
    static short[] filter(short[] in, double f, int mode, double q) {
        if (f <= 0 || f >= SR / 2.0) return in.clone();
        Biquad b = mode == 0 ? Biquad.highpass(f, q) : Biquad.lowpass(f, q);
        short[] out = new short[in.length];
        for (int i = 0; i < in.length; i++) out[i] = (short) clamp(b.process(in[i]));
        return out;
    }

    static short[] band(short[] in, double lo, double hi) {
        short[] x = filter(in, lo, 0, 0.7);
        return filter(x, hi, 1, 0.7);
    }

    // ---------------- time / amplitude effects ----------------

    static short[] ring(short[] in, double hz, double depth) {
        short[] out = new short[in.length];
        double w = 2.0 * Math.PI * hz / SR;
        for (int i = 0; i < in.length; i++) {
            double m = 1.0 - depth + depth * Math.sin(w * i);
            out[i] = (short) clamp(in[i] * m);
        }
        return out;
    }

    static short[] echo(short[] in, double ms, double feedback, double mix) {
        int d = (int) Math.round(ms * SR / 1000.0);
        if (d < 1) return in.clone();
        double[] line = new double[in.length];
        short[] out = new short[in.length];
        for (int i = 0; i < in.length; i++) {
            double x = in[i];
            double e = i >= d ? line[i - d] : 0.0;
            line[i] = x + e * feedback;
            out[i] = (short) clamp(x + e * mix);
        }
        return out;
    }

    static short[] reverb(short[] in) {
        short[] a = echo(in, 55, 0.40, 0.40);
        short[] b = echo(a, 97, 0.35, 0.35);
        short[] c = echo(b, 163, 0.30, 0.30);
        short[] d = echo(c, 251, 0.25, 0.25);
        short[] out = new short[in.length];
        for (int i = 0; i < in.length; i++) out[i] = (short) clamp(d[i]);
        return out;
    }

    static short[] tremolo(short[] in, double hz, double depth) {
        short[] out = new short[in.length];
        double w = 2.0 * Math.PI * hz / SR;
        for (int i = 0; i < in.length; i++) {
            double m = 1.0 - depth * (0.5 - 0.5 * Math.cos(w * i));
            out[i] = (short) clamp(in[i] * m);
        }
        return out;
    }

    static short[] vibrato(short[] in, double hz, double depthSec) {
        int base = (int) Math.round(0.012 * SR);
        double amp = depthSec * SR;
        short[] out = new short[in.length];
        double w = 2.0 * Math.PI * hz / SR;
        for (int i = 0; i < in.length; i++) {
            double pos = i - base - amp * Math.sin(w * i);
            if (pos < 0) { out[i] = 0; continue; }
            int p0 = (int) pos;
            if (p0 >= in.length - 1) { out[i] = 0; continue; }
            double f = pos - p0;
            out[i] = (short) clamp(in[p0] * (1.0 - f) + in[p0 + 1] * f);
        }
        return out;
    }

    static short[] drive(short[] in, double k) {
        short[] out = new short[in.length];
        double norm = Math.tanh(k);
        for (int i = 0; i < in.length; i++) {
            double x = in[i] / 32768.0;
            out[i] = (short) clamp(Math.tanh(k * x) / norm * 32767.0);
        }
        return out;
    }

    // ---------------- helpers ----------------

    static short[] finish(short[] in) {
        int n = in.length;
        if (n < 2) return in;
        int fade = Math.min(240, n / 4);
        for (int i = 0; i < fade; i++) {
            double g = (double) i / fade;
            in[i] = (short) (in[i] * g);
            in[n - 1 - i] = (short) (in[n - 1 - i] * g);
        }
        int peak = 0;
        for (int i = 0; i < n; i++) {
            int a = Math.abs(in[i]);
            if (a > peak) peak = a;
        }
        if (peak > 0) {
            double g = (0.92 * 32767.0) / peak;
            if (g < 1.0) {
                for (int i = 0; i < n; i++) in[i] = (short) clamp(in[i] * g);
            }
        }
        return in;
    }

    static double clamp(double v) {
        if (v > 32767.0) return 32767.0;
        if (v < -32768.0) return -32768.0;
        return v;
    }

    static int clamp(int v) {
        if (v > 32767) return 32767;
        if (v < -32768) return -32768;
        return v;
    }
}
