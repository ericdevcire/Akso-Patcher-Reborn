package axoloti.live.host;

/**
 * Akso/Axoloti-compatible DSP math helpers for the Java Host Live engine.
 *
 * Conventions:
 * - Sample rate: 48,000 Hz, k-rate block size: 16 samples (3,000 Hz).
 * - Audio signals: float[16] in [-1.0, +1.0] (corresponding to Q27 +-1<<27).
 * - Akso frac32 parameter/signal values in Java UI are doubles in [-64, +64] (bipolar)
 *   or [0, +64] (unipolar). Normalized form is value / 64.0f in [-1, +1] or [0, 1].
 * - Akso pitch: 0.0 == MIDI note 64 (E4, 329.62756 Hz); +1.0 == +1 semitone.
 */
public final class HostDspMath {

    public static final float SR = HostDeviceManager.SAMPLE_RATE;
    public static final float INV_SR = 1.0f / SR;
    public static final float KR = SR / HostDeviceManager.BUFSIZE; // 3000 Hz
    public static final float TWO_PI = (float) (2.0 * Math.PI);

    private HostDspMath() {
    }

    /**
     * Converts Akso pitch (in semitones relative to MIDI 64 / E4) to frequency in Hz.
     */
    public static float pitchToFreq(float aksoPitch) {
        double f = 440.0 * Math.pow(2.0, (aksoPitch - 5.0) / 12.0);
        if (f < 0.01) {
            return 0.01f;
        }
        if (f > 22000.0) {
            return 22000.0f;
        }
        return (float) f;
    }

    /**
     * Converts Akso LFO pitch (typically -64..+64 where 0 ~ 1.0 Hz) to Hz.
     */
    public static float lfoPitchToFreq(float aksoPitch) {
        double f = Math.pow(2.0, (aksoPitch - 0.0) / 12.0) * 1.0;
        if (f < 0.005) {
            return 0.005f;
        }
        if (f > 200.0) {
            return 200.0f;
        }
        return (float) f;
    }

    /**
     * Converts Akso envelope time parameter (-64..+64) to seconds (~0.001s to ~12s).
     */
    public static float envParamToSeconds(float aksoParam) {
        // -64 => ~1ms, 0 => ~0.12s, +64 => ~12s
        double norm = clamp((aksoParam + 64.0) / 128.0, 0.0, 1.0);
        return (float) (0.001 * Math.pow(12000.0, norm));
    }

    /**
     * One-pole exponential coefficient per k-rate tick (3000 Hz) for a given time in seconds.
     */
    public static float kRateAlpha(float seconds) {
        if (seconds <= 0.0005f) {
            return 1.0f;
        }
        return (float) (1.0 - Math.exp(-1.0 / (seconds * KR)));
    }

    /**
     * PolyBLEP residual for anti-aliased sawtooth and square waveforms.
     */
    public static float polyBlep(double t, double dt) {
        if (dt <= 0.0) {
            return 0f;
        }
        if (t < dt) {
            double x = t / dt;
            return (float) (x + x - x * x - 1.0);
        } else if (t > 1.0 - dt) {
            double x = (t - 1.0) / dt;
            return (float) (x * x + x + x + 1.0);
        }
        return 0f;
    }

    public static float softClip(float x) {
        if (x > 3.0f) {
            return 1.0f;
        }
        if (x < -3.0f) {
            return -1.0f;
        }
        float x2 = x * x;
        return x * (27.0f + x2) / (27.0f + 9.0f * x2);
    }

    public static float clamp(float v, float lo, float hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static double clamp(double v, double lo, double hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static int clampInt(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    public static float midiNoteToAksoPitch(int midiNote) {
        return (float) (midiNote - 64);
    }

    public static float midiVelToAkso(int velocity) {
        return (velocity / 127.0f) * 64.0f;
    }
}
