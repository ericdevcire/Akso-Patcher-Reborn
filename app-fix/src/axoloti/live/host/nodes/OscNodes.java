package axoloti.live.host.nodes;

import axoloti.live.host.HostDspMath;
import axoloti.live.host.HostNode;
import axoloti.live.host.HostPatchContext;
import axoloti.patch.object.IAxoObjectInstance;
import java.util.Random;

/**
 * Oscillator and Noise synthesis nodes (osc/*, REBORN/osc/*, noise/*).
 */
public final class OscNodes {

    private OscNodes() {
    }

    public static HostNode create(IAxoObjectInstance inst, String t) {
        if (t.contains("osc_morph")) {
            return new OscMorphNode(inst);
        }
        if (t.contains("osc_hybrid")) {
            return new OscHybridNode(inst);
        }
        if (t.contains("osc_reson")) {
            return new OscResonNode(inst);
        }
        if (t.startsWith("osc/brds/")) {
            return new BraidsMacroOscNode(inst, t);
        }
        if (t.startsWith("osc/supersaw")) {
            return new SuperOscNode(inst, true);
        }
        if (t.startsWith("osc/supersquare")) {
            return new SuperOscNode(inst, false);
        }
        if (t.startsWith("osc/sine")) {
            return new BasicOscNode(inst, BasicOscNode.Wave.SINE, t.contains("lin"));
        }
        if (t.startsWith("osc/saw")) {
            return new BasicOscNode(inst, BasicOscNode.Wave.SAW, false);
        }
        if (t.startsWith("osc/square")) {
            return new BasicOscNode(inst, BasicOscNode.Wave.SQUARE, false);
        }
        if (t.startsWith("osc/pwm")) {
            return new BasicOscNode(inst, BasicOscNode.Wave.PWM, false);
        }
        if (t.startsWith("osc/tri")) {
            return new BasicOscNode(inst, BasicOscNode.Wave.TRI, false);
        }
        if (t.startsWith("osc/phasor")) {
            return new BasicOscNode(inst, BasicOscNode.Wave.PHASOR, t.contains("lin"));
        }
        if (t.startsWith("osc/")) {
            return new BasicOscNode(inst, BasicOscNode.Wave.SAW, false);
        }
        if (t.startsWith("noise/pink")) {
            return new NoiseNode(inst, NoiseNode.Mode.PINK);
        }
        if (t.startsWith("noise/gaussian")) {
            return new NoiseNode(inst, NoiseNode.Mode.GAUSSIAN);
        }
        if (t.startsWith("noise/")) {
            return new NoiseNode(inst, NoiseNode.Mode.UNIFORM);
        }
        return null;
    }

    private static final class BasicOscNode extends HostNode {
        enum Wave { SINE, SAW, SQUARE, PWM, TRI, PHASOR }

        private final Wave wave;
        private final boolean linFreq;
        private double phase = 0.0;
        private double prevFreq = -1.0;
        private float prevSync = 0f;

        BasicOscNode(IAxoObjectInstance inst, Wave wave, boolean linFreq) {
            super(inst);
            this.wave = wave;
            this.linFreq = linFreq;
        }

        @Override
        public void process(HostPatchContext ctx) {
            float pitchParam = paramAkso("pitch", paramAkso(0, 0f));
            float pitchIn = hasInlet("pitch") ? inAkso("pitch") : 0f;
            double targetFreq = linFreq
                    ? Math.max(0.01, Math.abs(pitchParam + pitchIn) * 100.0)
                    : HostDspMath.pitchToFreq(pitchParam + pitchIn);
            if (prevFreq < 0.0) {
                prevFreq = targetFreq;
            }
            double freqStep = (targetFreq - prevFreq) / B;
            double curFreq = prevFreq;
            prevFreq = targetFreq;

            float[] fmIn = hasInlet("freq") ? inAudio("freq") : null;
            float[] pmIn = hasInlet("phase") ? inAudio("phase") : null;
            float[] syncIn = hasInlet("sync") ? inAudio("sync") : null;
            float pw = 0.5f;
            if (wave == Wave.PWM) {
                pw = HostDspMath.clamp(0.5f + 0.45f * (hasInlet("pw") ? inNorm("pw") : paramNorm("pw", 0f)), 0.05f, 0.95f);
            }

            float[] out = outAudio(0);
            float[] out2 = outletCount() > 1 ? outAudio(1) : null;

            for (int i = 0; i < B; i++) {
                curFreq += freqStep;
                if (syncIn != null) {
                    if (prevSync <= 0f && syncIn[i] > 0f) {
                        phase = 0.0;
                    }
                    prevSync = syncIn[i];
                }
                double dt = curFreq * HostDspMath.INV_SR;
                if (fmIn != null) {
                    // Akso sine.axo: Phase += freq + inlet_freq (Q27 over uint32 => 1/32 cycle/sample)
                    dt += fmIn[i] * (1.0 / 32.0);
                }
                if (dt > 0.48) dt = 0.48;
                if (dt < -0.48) dt = -0.48;

                double ph = phase;
                if (pmIn != null) {
                    ph = ph + pmIn[i] * 0.5;
                    ph -= Math.floor(ph);
                }

                double absDt = Math.abs(dt);
                float s;
                switch (wave) {
                    case SINE:
                        s = (float) Math.sin(ph * HostDspMath.TWO_PI);
                        break;
                    case SAW:
                        s = (float) (2.0 * ph - 1.0) - HostDspMath.polyBlep(ph, absDt);
                        break;
                    case SQUARE: {
                        double pHalf = ph + 0.5;
                        if (pHalf >= 1.0) pHalf -= 1.0;
                        s = (ph < 0.5 ? 1.0f : -1.0f)
                                + HostDspMath.polyBlep(ph, absDt)
                                - HostDspMath.polyBlep(pHalf, absDt);
                        break;
                    }
                    case PWM: {
                        double pPw = ph + (1.0 - pw);
                        if (pPw >= 1.0) pPw -= 1.0;
                        s = (ph < pw ? 1.0f : -1.0f)
                                + HostDspMath.polyBlep(ph, absDt)
                                - HostDspMath.polyBlep(pPw, absDt);
                        break;
                    }
                    case TRI:
                        s = (float) ((ph < 0.25) ? (4.0 * ph)
                                : ((ph < 0.75) ? (2.0 - 4.0 * ph) : (4.0 * ph - 4.0)));
                        break;
                    case PHASOR:
                    default:
                        s = (float) (2.0 * ph - 1.0);
                        break;
                }
                out[i] = s * 0.85f;
                if (out2 != null) {
                    out2[i] = (float) Math.cos(ph * HostDspMath.TWO_PI) * 0.85f;
                }
                phase += dt;
                phase -= Math.floor(phase);
            }
            syncOutAudioToAkso(0);
        }
    }

    /**
     * Multi-voice detuned SuperSaw / SuperSquare oscillator.
     */
    private static final class SuperOscNode extends HostNode {
        private static final float[] DETUNE_RATIOS = {-0.11f, -0.06f, -0.02f, 0.0f, 0.02f, 0.06f, 0.11f};
        private final double[] phases = new double[7];
        private final boolean isSaw;

        SuperOscNode(IAxoObjectInstance inst, boolean isSaw) {
            super(inst);
            this.isSaw = isSaw;
            for (int v = 0; v < 7; v++) {
                phases[v] = v / 7.0;
            }
        }

        @Override
        public void process(HostPatchContext ctx) {
            float pitch = paramAkso("pitch", paramAkso(0, 0f)) + (hasInlet("pitch") ? inAkso("pitch") : 0f);
            float detune = Math.abs(paramNorm("detune", paramNorm(1, 0.25f)) + (hasInlet("detune") ? inNorm("detune") : 0f));
            float baseFreq = HostDspMath.pitchToFreq(pitch);
            float[] out = outAudio(0);

            for (int i = 0; i < B; i++) {
                float sum = 0f;
                for (int v = 0; v < 7; v++) {
                    double f = baseFreq * (1.0 + DETUNE_RATIOS[v] * detune * 0.35);
                    double dt = Math.min(0.48, f * HostDspMath.INV_SR);
                    double ph = phases[v];
                    if (isSaw) {
                        sum += (float) (2.0 * ph - 1.0) - HostDspMath.polyBlep(ph, dt);
                    } else {
                        double pHalf = ph + 0.5;
                        if (pHalf >= 1.0) pHalf -= 1.0;
                        sum += (ph < 0.5 ? 1.0f : -1.0f)
                                + HostDspMath.polyBlep(ph, dt)
                                - HostDspMath.polyBlep(pHalf, dt);
                    }
                    ph += dt;
                    if (ph >= 1.0) {
                        ph -= 1.0;
                    }
                    phases[v] = ph;
                }
                out[i] = sum * 0.22f;
            }
            syncOutAudioToAkso(0);
        }
    }

    /**
     * Exact Java port of objects/REBORN/osc/osc_morph.axo:
     * Continuous morph 0:Sin -> 16:Tri -> 32:Saw -> 48:Sqr -> 64:Noise,
     * with Thru-Zero PM / Exp FM, Bipolar Ring / Unipolar AM, and Hard Sync.
     */
    private static final class OscMorphNode extends HostNode {
        private double phase = 0.0;
        private double prevBaseDt = -1.0;
        private float prevSync = 0f;
        private int rngState = 0x2468ACE1;

        OscMorphNode(IAxoObjectInstance inst) {
            super(inst);
        }

        private float randBi() {
            int x = rngState;
            x ^= x << 13;
            x ^= x >>> 17;
            x ^= x << 5;
            rngState = x;
            return x * (1.0f / 2147483648.0f);
        }

        private float evalMorph(double p, double dt, float morph) {
            float seg = HostDspMath.clamp(morph * 4.0f, 0.0f, 4.0f);
            float wSin = (float) Math.sin(HostDspMath.TWO_PI * p);
            float wTri = (float) ((p < 0.25) ? (4.0 * p) : ((p < 0.75) ? (2.0 - 4.0 * p) : (4.0 * p - 4.0)));
            if (seg < 1.0f) {
                return wSin + (wTri - wSin) * seg;
            }
            float wSaw = (float) (2.0 * p - 1.0) - HostDspMath.polyBlep(p, dt);
            if (seg < 2.0f) {
                return wTri + (wSaw - wTri) * (seg - 1.0f);
            }
            double pHalf = p + 0.5;
            if (pHalf >= 1.0) pHalf -= 1.0;
            float wSqr = ((p < 0.5) ? 1.0f : -1.0f)
                    + HostDspMath.polyBlep(p, dt)
                    - HostDspMath.polyBlep(pHalf, dt);
            if (seg < 3.0f) {
                return wSaw + (wSqr - wSaw) * (seg - 2.0f);
            }
            float wNoise = randBi();
            return wSqr + (wNoise - wSqr) * (seg - 3.0f);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float pitch = paramAkso("pitch", paramAkso(0, 0f)) + (hasInlet("pitch") ? inAkso("pitch") : 0f);
            double targetDt = Math.min(0.48, HostDspMath.pitchToFreq(pitch) * HostDspMath.INV_SR);
            if (prevBaseDt < 0.0) {
                prevBaseDt = targetDt;
            }
            double dtStep = (targetDt - prevBaseDt) / B;
            double baseDt = prevBaseDt;
            prevBaseDt = targetDt;

            float morph = HostDspMath.clamp(
                    paramNorm("morph", paramNorm(1, 0f)) + (hasInlet("morph_cv") ? inNorm("morph_cv") : 0f),
                    0f, 1f);
            float fmAmt = HostDspMath.clamp(
                    paramNorm("fm_amt", paramNorm(2, 0f)) + (hasInlet("fm_amt_cv") ? inNorm("fm_amt_cv") : 0f),
                    0f, 1f);
            int fmMode = paramInt("fm_mode", 0);
            float ringAmt = HostDspMath.clamp(
                    paramNorm("ring_amt", paramNorm(4, 0f)) + (hasInlet("ring_amt_cv") ? inNorm("ring_amt_cv") : 0f),
                    0f, 1f);
            int ringMode = paramInt("ring_mode", 0);

            float[] fmInBuf = hasInlet("fm_in") ? inAudio("fm_in") : null;
            float[] ringInBuf = hasInlet("ring_in") ? inAudio("ring_in") : null;
            float[] syncBuf = hasInlet("sync") ? inAudio("sync") : null;
            float[] out = outAudio(0);

            for (int i = 0; i < B; i++) {
                baseDt += dtStep;
                if (syncBuf != null) {
                    if (prevSync <= 0f && syncBuf[i] > 0f) {
                        phase = 0.0;
                    }
                    prevSync = syncBuf[i];
                }

                float fmIn = (fmInBuf != null) ? fmInBuf[i] : 0f;
                double dt = baseDt;
                double pEval = phase;

                if (fmMode == 1 && fmAmt > 0.0001f) {
                    dt = baseDt * Math.pow(2.0, fmIn * fmAmt * 4.0);
                    if (dt > 0.48) dt = 0.48;
                    if (dt < 0.0) dt = 0.0;
                } else if (fmAmt > 0.0001f) {
                    pEval = phase + fmIn * fmAmt * 1.5;
                    pEval -= Math.floor(pEval);
                }

                float s = evalMorph(pEval, dt, morph);

                if (ringAmt > 0.0001f && ringInBuf != null) {
                    float rIn = ringInBuf[i];
                    float mod = (ringMode == 1) ? (0.5f + 0.5f * rIn) : rIn;
                    s = s * (1.0f - ringAmt) + (s * mod) * ringAmt;
                }

                out[i] = HostDspMath.clamp(s, -1f, 1f) * 0.85f;
                phase += dt;
                phase -= Math.floor(phase);
            }
            syncOutAudioToAkso(0);
        }
    }

    /**
     * Mutable Instruments Braids-inspired synthesis for osc/brds/* objects.
     */
    private static final class BraidsMacroOscNode extends HostNode {
        private final String sub;
        private double phase = 0.0;
        private double modPhase = 0.0;
        private double subPhase = 0.0;
        private final Random rng = new Random();
        private float env = 0f;
        private boolean prevStrike = false;

        BraidsMacroOscNode(IAxoObjectInstance inst, String t) {
            super(inst);
            this.sub = t.substring("osc/brds/".length());
        }

        @Override
        public void process(HostPatchContext ctx) {
            float pitch = paramAkso("pitch", paramAkso(0, 0f)) + (hasInlet("pitch") ? inAkso("pitch") : 0f);
            float timbre = HostDspMath.clamp(
                    paramNorm("timbre", paramNorm(1, 0.5f)) + (hasInlet("timbre") ? inNorm("timbre") : 0f),
                    0f, 1f);
            float color = HostDspMath.clamp(
                    paramNorm("color", paramNorm(2, 0.5f)) + (hasInlet("color") ? inNorm("color") : 0f),
                    0f, 1f);
            boolean strike = hasInlet("strike") && inBool("strike");
            if (strike && !prevStrike) {
                env = 1.0f;
            }
            prevStrike = strike;

            float freq = HostDspMath.pitchToFreq(pitch);
            double dt = Math.min(0.48, freq * HostDspMath.INV_SR);
            float[] out = outAudio(0);

            for (int i = 0; i < B; i++) {
                float s;
                if (sub.contains("fm") || sub.contains("bell") || sub.contains("cymbal")) {
                    double ratio = 1.0 + Math.floor(color * 7.0) * 0.5 + (sub.contains("bell") ? 0.414 : 0.0);
                    double mod = Math.sin(modPhase * HostDspMath.TWO_PI) * (timbre * 5.0);
                    s = (float) Math.sin(phase * HostDspMath.TWO_PI + mod);
                    modPhase = (modPhase + dt * ratio) % 1.0;
                } else if (sub.contains("fold") || sub.contains("vosim") || sub.contains("vowel")) {
                    float base = (float) Math.sin(phase * HostDspMath.TWO_PI);
                    s = (float) Math.sin(base * (1.0f + timbre * 8.0f) + color * 2.0f);
                } else if (sub.contains("pluck") || sub.contains("struck") || sub.contains("kick") || sub.contains("snare")) {
                    float tone = (float) Math.sin(phase * HostDspMath.TWO_PI * (1.0 + env * color * 2.0));
                    float noise = (rng.nextFloat() * 2f - 1f) * (sub.contains("snare") ? 0.7f : 0.15f);
                    s = (tone + noise * timbre) * (hasInlet("strike") ? env : 1.0f);
                    env *= 0.9992f - (1.0f - timbre) * 0.0006f;
                } else if (sub.contains("noise") || sub.contains("particle")) {
                    s = (rng.nextFloat() * 2f - 1f) * 0.7f;
                } else {
                    float saw1 = (float) (2.0 * phase - 1.0) - HostDspMath.polyBlep(phase, dt);
                    float saw2 = (float) (2.0 * subPhase - 1.0) - HostDspMath.polyBlep(subPhase, Math.min(0.48, dt * (1.0 + color * 0.03)));
                    float sq = (phase < (0.1 + 0.8 * timbre) ? 1.0f : -1.0f);
                    s = saw1 * (1.0f - timbre * 0.5f) + saw2 * 0.4f * color + sq * timbre * 0.35f;
                    subPhase = (subPhase + dt * (1.0 + color * 0.025)) % 1.0;
                }
                out[i] = HostDspMath.softClip(s) * 0.8f;
                phase = (phase + dt) % 1.0;
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class NoiseNode extends HostNode {
        enum Mode { UNIFORM, GAUSSIAN, PINK }

        private final Mode mode;
        private final Random rng = new Random();
        private float b0, b1, b2, b3, b4, b5, b6;

        NoiseNode(IAxoObjectInstance inst, Mode mode) {
            super(inst);
            this.mode = mode;
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                float s;
                switch (mode) {
                    case GAUSSIAN:
                        s = (float) (rng.nextGaussian() * 0.33);
                        break;
                    case PINK:
                        float w = rng.nextFloat() * 2f - 1f;
                        b0 = 0.99886f * b0 + w * 0.0555179f;
                        b1 = 0.99332f * b1 + w * 0.0750759f;
                        b2 = 0.96900f * b2 + w * 0.1538520f;
                        b3 = 0.86650f * b3 + w * 0.3104856f;
                        b4 = 0.55000f * b4 + w * 0.5329522f;
                        b5 = -0.7616f * b5 - w * 0.0168980f;
                        s = (b0 + b1 + b2 + b3 + b4 + b5 + b6 + w * 0.5362f) * 0.14f;
                        b6 = w * 0.115926f;
                        break;
                    case UNIFORM:
                    default:
                        s = rng.nextFloat() * 2f - 1f;
                        break;
                }
                out[i] = s * 0.8f;
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class OscHybridNode extends HostNode {
        private static final int MAX_VOICES = 8;
        private final double[] phase = new double[MAX_VOICES];
        private final float[] noiseLp = new float[MAX_VOICES];
        private final float[] noiseBp = new float[MAX_VOICES];
        private final Random rng = new Random(0x13579BDFL);
        private float envFol = 0f;

        OscHybridNode(IAxoObjectInstance inst) {
            super(inst);
            for (int v = 0; v < MAX_VOICES; v++) {
                phase[v] = (double) v / MAX_VOICES;
            }
        }

        @Override
        public void process(HostPatchContext ctx) {
            int nVoices = Math.max(4, Math.min(MAX_VOICES, attrInt("voices", 6)));
            float pitch = paramAkso("pitch", 0f) + (hasInlet("pitch") ? inAkso("pitch") : 0f);
            double baseDt = HostDspMath.pitchToFreq(pitch) * HostDspMath.INV_SR;

            float detune = HostDspMath.clamp(paramNorm("detune", 0f) + (hasInlet("detune_cv") ? inNorm("detune_cv") : 0f), 0f, 1f);
            float spread = HostDspMath.clamp(paramNorm("spread", 0f) + (hasInlet("spread_cv") ? inNorm("spread_cv") : 0f), 0f, 1f);
            float sinLvl = HostDspMath.clamp(paramNorm("sin_lvl", 0f), 0f, 1f);
            float triLvl = HostDspMath.clamp(paramNorm("tri_lvl", 0f), 0f, 1f);
            float rectLvl = HostDspMath.clamp(paramNorm("rect_lvl", 0f), 0f, 1f);
            float noiseLvl = HostDspMath.clamp(paramNorm("noise_lvl", 0f), 0f, 1f);
            float timbre = HostDspMath.clamp(paramNorm("timbre", 0f) + (hasInlet("timbre_cv") ? inNorm("timbre_cv") : 0f), 0f, 1f);
            float follow = HostDspMath.clamp(paramNorm("follow", 0f) + (hasInlet("follow_cv") ? inNorm("follow_cv") : 0f), -1f, 1f);
            float inMix = HostDspMath.clamp(paramNorm("in_mix", 0f), 0f, 1f);

            float triSlope = 0.05f + 0.45f * (1.0f - timbre);
            float rectPw = 0.5f - 0.46f * timbre;
            float pmDepth = timbre * 0.35f;
            float svfF = 0.04f + timbre * 0.45f;
            float svfQ = 0.95f - timbre * 0.65f;
            float voiceNorm = (float) (1.0 / Math.sqrt(nVoices));

            double[] voiceDt = new double[nVoices];
            float[] panL = new float[nVoices];
            float[] panR = new float[nVoices];
            for (int v = 0; v < nVoices; v++) {
                float frac = (nVoices > 1) ? ((float) v / (nVoices - 1) * 2.0f - 1.0f) : 0.0f;
                double dt = baseDt * Math.pow(2.0, frac * detune);
                voiceDt[v] = Math.min(0.45, dt);
                float pan = 0.5f + 0.5f * frac * spread;
                panL[v] = (float) Math.cos(pan * Math.PI * 0.5);
                panR[v] = (float) Math.sin(pan * Math.PI * 0.5);
            }

            float[] inL = hasInlet("inl") ? inAudio("inl") : null;
            float[] inR = hasInlet("inr") ? inAudio("inr") : null;
            float[] outL = outAudio(0);
            float[] outR = outletCount() > 1 ? outAudio(1) : outL;

            for (int i = 0; i < B; i++) {
                float dryL = (inL != null) ? inL[i] : 0f;
                float dryR = (inR != null) ? inR[i] : dryL;
                float inAbs = 0.5f * (Math.abs(dryL) + Math.abs(dryR));
                float coeff = (inAbs > envFol) ? 0.025f : 0.0018f;
                envFol += coeff * (inAbs - envFol);

                float dynGain = 1.0f;
                if (follow > 0.001f) {
                    float envScaled = Math.min(1.0f, envFol * 4.0f);
                    dynGain = (1.0f - follow) + follow * envScaled;
                } else if (follow < -0.001f) {
                    float envScaled = Math.min(1.0f, envFol * 4.5f);
                    dynGain = Math.max(0.0f, 1.0f - (-follow) * envScaled);
                }

                float sumL = 0f;
                float sumR = 0f;
                for (int v = 0; v < nVoices; v++) {
                    double p = phase[v];
                    float sig = 0f;
                    if (sinLvl > 0.001f) {
                        double pm = p + pmDepth * Math.sin(HostDspMath.TWO_PI * p);
                        sig += sinLvl * (float) Math.sin(HostDspMath.TWO_PI * pm);
                    }
                    if (triLvl > 0.001f) {
                        float pf = (float) p;
                        float wTri = (pf < triSlope)
                                ? (-1.0f + 2.0f * (pf / triSlope))
                                : (1.0f - 2.0f * ((pf - triSlope) / (1.0f - triSlope)));
                        sig += triLvl * wTri;
                    }
                    if (rectLvl > 0.001f) {
                        sig += rectLvl * ((p < rectPw) ? 1.0f : -1.0f);
                    }
                    if (noiseLvl > 0.001f) {
                        float n = rng.nextFloat() * 2.0f - 1.0f;
                        float fVoice = Math.min(0.7f, svfF * (0.7f + 0.6f * ((float) v / nVoices)));
                        float hp = n - noiseLp[v] - svfQ * noiseBp[v];
                        noiseBp[v] += fVoice * hp;
                        noiseLp[v] += fVoice * noiseBp[v];
                        sig += noiseLvl * (noiseLp[v] * (1.0f - timbre) + noiseBp[v] * timbre);
                    }
                    p += voiceDt[v];
                    if (p >= 1.0) p -= 1.0;
                    phase[v] = p;
                    sumL += sig * panL[v];
                    sumR += sig * panR[v];
                }

                float sL = HostDspMath.softClip(sumL * voiceNorm * dynGain * 0.75f + dryL * inMix);
                float sR = HostDspMath.softClip(sumR * voiceNorm * dynGain * 0.75f + dryR * inMix);
                outL[i] = sL;
                if (outR != outL) {
                    outR[i] = sR;
                }
            }
            syncOutAudioToAkso(0);
            if (outletCount() > 1) {
                syncOutAudioToAkso(1);
            }
        }
    }

    private static final class OscResonNode extends HostNode {
        private static final int MAX_RES = 6;
        private static final int MAX_DELAY = 2048;
        private static final int DELAY_MASK = MAX_DELAY - 1;
        private static final float[][] CHORD_RATIOS = {
            { 1.0f, 2.0f, 3.0f, 4.0f, 5.0f, 6.0f },
            { 1.0f, 1.5f, 2.0f, 3.0f, 4.5f, 6.0f },
            { 1.0f, 1.1892f, 1.4983f, 1.7818f, 2.2449f, 2.9966f },
            { 1.0f, 1.4142f, 1.7321f, 2.317f, 2.871f, 3.618f }
        };

        private final float[][] delayBuf = new float[MAX_RES][MAX_DELAY];
        private final int[] writePos = new int[MAX_RES];
        private final float[] lpState = new float[MAX_RES];
        private final float[] dcIn = new float[MAX_RES];
        private final float[] dcOut = new float[MAX_RES];
        private final Random rng = new Random(0x7319BDF5L);
        private float exciteLp = 0f;
        private float strikeEnv = 0f;
        private boolean prevTrig = false;

        OscResonNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            int nRes = Math.max(4, Math.min(MAX_RES, attrInt("voices", 6)));
            float pitch = paramAkso("pitch", 0f) + (hasInlet("pitch") ? inAkso("pitch") : 0f);
            float baseHz = HostDspMath.clamp(HostDspMath.pitchToFreq(pitch), 28.0f, 4000.0f);

            float spread = HostDspMath.clamp(paramNorm("spread", 0f) + (hasInlet("spread_cv") ? inNorm("spread_cv") : 0f), 0f, 1f);
            float decay = HostDspMath.clamp(paramNorm("decay", 0.5f) + (hasInlet("decay_cv") ? inNorm("decay_cv") : 0f), 0f, 1f);
            float damp = HostDspMath.clamp(paramNorm("damp", 0.3f) + (hasInlet("damp_cv") ? inNorm("damp_cv") : 0f), 0f, 1f);
            float excite = HostDspMath.clamp(paramNorm("excite", 0f) + (hasInlet("excite_cv") ? inNorm("excite_cv") : 0f), 0f, 1f);
            float inLvl = HostDspMath.clamp(paramNorm("in_lvl", 0f), 0f, 1f);
            float stereo = HostDspMath.clamp(paramNorm("stereo", 0.5f), 0f, 1f);
            int chordMode = Math.max(0, Math.min(3, paramInt("chord", 0)));

            boolean trig = hasInlet("trig") && inBool("trig");
            if (trig && !prevTrig) {
                strikeEnv = 1.0f;
            }
            prevTrig = trig;

            float fbGain = 0.72f + decay * 0.275f;
            float lpCoeff = 0.92f - damp * 0.82f;
            float[] delaySamples = new float[nRes];
            float[] panL = new float[nRes];
            float[] panR = new float[nRes];
            for (int r = 0; r < nRes; r++) {
                float targetRatio = CHORD_RATIOS[chordMode][r];
                float ratio = 1.0f + (targetRatio - 1.0f) * spread;
                float d = (float) HostDspMath.SR / (baseHz * ratio);
                delaySamples[r] = HostDspMath.clamp(d, 8.0f, MAX_DELAY - 4.0f);
                float frac = (nRes > 1) ? ((float) r / (nRes - 1) * 2.0f - 1.0f) : 0.0f;
                float pan = 0.5f + 0.5f * frac * stereo;
                panL[r] = (float) Math.cos(pan * Math.PI * 0.5);
                panR[r] = (float) Math.sin(pan * Math.PI * 0.5);
            }
            float norm = (float) (0.65 / Math.sqrt(nRes));

            float[] inL = hasInlet("inl") ? inAudio("inl") : null;
            float[] inR = hasInlet("inr") ? inAudio("inr") : null;
            float[] outL = outAudio(0);
            float[] outR = outletCount() > 1 ? outAudio(1) : outL;

            for (int i = 0; i < B; i++) {
                float extL = (inL != null) ? inL[i] : 0f;
                float extR = (inR != null) ? inR[i] : extL;
                float extMono = 0.5f * (extL + extR) * inLvl;

                float rawNoise = rng.nextFloat() * 2.0f - 1.0f;
                exciteLp += 0.22f * (rawNoise - exciteLp);
                float internalEx = exciteLp * (excite * 0.14f + strikeEnv * 0.65f);
                strikeEnv *= 0.992f;
                if (strikeEnv < 0.0001f) strikeEnv = 0f;

                float exc = extMono + internalEx;
                float sumL = 0f;
                float sumR = 0f;

                for (int r = 0; r < nRes; r++) {
                    float[] buf = delayBuf[r];
                    int wp = writePos[r];
                    float rp = wp - delaySamples[r];
                    while (rp < 0f) rp += MAX_DELAY;
                    int i0 = ((int) rp) & DELAY_MASK;
                    int i1 = (i0 + 1) & DELAY_MASK;
                    float frac = rp - (float) Math.floor(rp);
                    float delayed = buf[i0] + frac * (buf[i1] - buf[i0]);

                    lpState[r] += lpCoeff * (delayed - lpState[r]);
                    float dc = lpState[r] - dcIn[r] + 0.995f * dcOut[r];
                    dcIn[r] = lpState[r];
                    dcOut[r] = dc;
                    buf[wp] = HostDspMath.softClip(exc + dc * fbGain);
                    writePos[r] = (wp + 1) & DELAY_MASK;

                    sumL += dc * panL[r];
                    sumR += dc * panR[r];
                }

                outL[i] = HostDspMath.softClip(sumL * norm);
                if (outR != outL) {
                    outR[i] = HostDspMath.softClip(sumR * norm);
                }
            }
            syncOutAudioToAkso(0);
            if (outletCount() > 1) {
                syncOutAudioToAkso(1);
            }
        }
    }
}
