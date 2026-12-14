package axoloti.live.host.nodes;

import axoloti.live.host.HostDspMath;
import axoloti.live.host.HostNode;
import axoloti.live.host.HostPatchContext;
import axoloti.patch.object.IAxoObjectInstance;

/**
 * Audio-rate and control-rate filter nodes (filter/*, kfilter/*, REBORN/filter/*).
 */
public final class FilterNodes {

    private FilterNodes() {
    }

    public static HostNode create(IAxoObjectInstance inst, String t) {
        if (t.contains("vcf_character")) {
            return new VcfCharacterNode(inst);
        }
        if (t.startsWith("kfilter/")) {
            return new KFilterNode(inst, t);
        }
        if (t.startsWith("filter/multimode")) {
            return new SvfFilterNode(inst, SvfFilterNode.Mode.MULTIMODE);
        }
        if (t.startsWith("filter/lp1")) {
            return new OnePoleFilterNode(inst, true);
        }
        if (t.startsWith("filter/hp1")) {
            return new OnePoleFilterNode(inst, false);
        }
        if (t.startsWith("filter/lp") || t.startsWith("filter/vcf")) {
            return new SvfFilterNode(inst, SvfFilterNode.Mode.LP);
        }
        if (t.startsWith("filter/hp")) {
            return new SvfFilterNode(inst, SvfFilterNode.Mode.HP);
        }
        if (t.startsWith("filter/bp")) {
            return new SvfFilterNode(inst, SvfFilterNode.Mode.BP);
        }
        if (t.startsWith("filter/allpass") || t.contains("/filter/allpass")) {
            return new AllpassNode(inst);
        }
        if (t.startsWith("filter/fdbkcomb")) {
            return new FdbkCombNode(inst);
        }
        if (t.startsWith("filter/delta")) {
            return new DeltaNode(inst);
        }
        if (t.startsWith("filter/integrator")) {
            return new IntegratorNode(inst, t.contains("leaky"));
        }
        if (t.startsWith("filter/eq")) {
            return new EqNode(inst);
        }
        if (t.startsWith("filter/")) {
            return new SvfFilterNode(inst, SvfFilterNode.Mode.LP);
        }
        return null;
    }

    /**
     * Chamberlin / Cytomic-inspired State Variable Filter (LP / HP / BP / Multimode).
     */
    private static final class SvfFilterNode extends HostNode {
        enum Mode { LP, HP, BP, MULTIMODE }

        private final Mode mode;
        private float ic1eq = 0f;
        private float ic2eq = 0f;

        SvfFilterNode(IAxoObjectInstance inst, Mode mode) {
            super(inst);
            this.mode = mode;
        }

        @Override
        public void process(HostPatchContext ctx) {
            float pitch = paramAkso("pitch", paramAkso("freq", paramAkso(0, 12f)))
                    + (hasInlet("pitch") ? inAkso("pitch") : (inletCount() > 1 ? inAkso(1) : 0f));
            float reso = HostDspMath.clamp(
                    paramNorm("reso", paramNorm("q", paramNorm(1, 0.1f)))
                            + (hasInlet("reso") ? inNorm("reso") : (inletCount() > 2 ? inNorm(2) : 0f)),
                    0f, 0.98f);

            float cutoff = HostDspMath.clamp(HostDspMath.pitchToFreq(pitch), 20f, 18000f);
            float g = (float) Math.tan(Math.PI * cutoff * HostDspMath.INV_SR);
            float k = 2.0f - 1.92f * reso; // damping
            float a1 = 1.0f / (1.0f + g * (g + k));
            float a2 = g * a1;
            float a3 = g * a2;

            float[] in = inAudio(0);
            float[] out0 = outAudio(0);
            float[] out1 = (mode == Mode.MULTIMODE && outletCount() > 1) ? outAudio(1) : null;
            float[] out2 = (mode == Mode.MULTIMODE && outletCount() > 2) ? outAudio(2) : null;

            for (int i = 0; i < B; i++) {
                float v0 = in[i];
                float v3 = v0 - ic2eq;
                float v1 = a1 * ic1eq + a2 * v3;
                float v2 = ic2eq + a2 * ic1eq + a3 * v3;
                ic1eq = HostDspMath.softClip(2.0f * v1 - ic1eq);
                ic2eq = HostDspMath.softClip(2.0f * v2 - ic2eq);

                float lp = v2;
                float bp = v1;
                float hp = v0 - k * v1 - v2;

                switch (mode) {
                    case LP:
                        out0[i] = lp;
                        break;
                    case HP:
                        out0[i] = hp;
                        break;
                    case BP:
                        out0[i] = bp;
                        break;
                    case MULTIMODE:
                        out0[i] = hp;
                        if (out1 != null) out1[i] = bp;
                        if (out2 != null) out2[i] = lp;
                        break;
                }
            }
            syncOutAudioToAkso(0);
        }
    }

    /**
     * Exact Java port of objects/REBORN/filter/vcf_character.axo:
     * 4 analog-modeled characters (0:Moog 24dB Ladder, 1:Korg MS-20, 2:SEM SVF, 3:Acid 303)
     * with 2x oversampling, keytrack, bipolar env_amt modulation, drive, and LP/BP/HP/Notch.
     */
    private static final class VcfCharacterNode extends HostNode {
        private float s1, s2, s3, s4;
        private float ic1eq, ic2eq;
        private float sk1, sk2;
        private float prevIn;

        VcfCharacterNode(IAxoObjectInstance inst) {
            super(inst);
        }

        private static float diodeClip(float x) {
            return HostDspMath.softClip(x + 0.12f * x * x);
        }

        private float stepMoog(float in, float g, float reso, int mode) {
            float k = reso * 3.85f;
            float comp = 0.45f * reso;
            float fb = HostDspMath.softClip(s4 - comp * in);
            float u = HostDspMath.softClip(in - k * fb);
            s1 += g * (u - HostDspMath.softClip(s1));
            s2 += g * (HostDspMath.softClip(s1) - HostDspMath.softClip(s2));
            s3 += g * (HostDspMath.softClip(s2) - HostDspMath.softClip(s3));
            s4 += g * (HostDspMath.softClip(s3) - HostDspMath.softClip(s4));
            if (mode == 0) return s4;
            if (mode == 1) return (s2 - s4) * 2.0f;
            if (mode == 2) return in - s1 - (s1 - s2) * 0.5f;
            return in - (s2 - s4) * 1.8f;
        }

        private float stepKorg(float in, float g, float reso, int mode) {
            float k = reso * 1.92f;
            float hpIn = (mode == 2) ? in : 0f;
            float lpIn = (mode == 0 || mode == 3) ? in : 0f;
            float bpIn = (mode == 1) ? in : 0f;
            float fb = diodeClip((sk1 - sk2) * k);
            sk1 = sk1 + g * (lpIn + bpIn + fb - sk1);
            sk2 = sk2 + g * (sk1 - sk2);
            if (mode == 0) return sk2;
            if (mode == 1) return (sk1 - sk2) * 1.8f;
            if (mode == 2) return hpIn - sk1;
            return in - (sk1 - sk2) * 1.7f;
        }

        private float stepSem(float in, float g, float reso, int mode) {
            float k = Math.max(0.06f, 2.0f - reso * 1.92f);
            float a1 = 1.0f / (1.0f + g * (g + k));
            float a2 = g * a1;
            float a3 = g * a2;
            float v3 = in - ic2eq;
            float v1 = a1 * ic1eq + a2 * v3;
            float v2 = ic2eq + a2 * ic1eq + a3 * v3;
            ic1eq = HostDspMath.softClip(2.0f * v1 - ic1eq);
            ic2eq = HostDspMath.softClip(2.0f * v2 - ic2eq);
            if (mode == 0) return v2;
            if (mode == 1) return v1;
            if (mode == 2) return in - k * v1 - v2;
            return in - k * v1;
        }

        private float stepAcid(float in, float g, float reso, int mode) {
            float k = reso * 3.4f;
            float u = diodeClip(in - k * s3);
            s1 += g * (u - s1);
            s2 += g * (s1 - s2);
            s3 += g * (s2 - s3);
            if (mode == 0) return s3;
            if (mode == 1) return (s1 - s3) * 1.8f;
            if (mode == 2) return in - s1;
            return in - (s1 - s3) * 1.6f;
        }

        @Override
        public void process(HostPatchContext ctx) {
            float keytrack = HostDspMath.clamp(
                    paramNorm("keytrack", 0f) + (hasInlet("keytrack_cv") ? inNorm("keytrack_cv") : 0f),
                    0f, 1f);
            float envAmt = HostDspMath.clamp(
                    paramNorm("env_amt", 0f) + (hasInlet("env_amt_cv") ? inNorm("env_amt_cv") : 0f),
                    -1f, 1f);
            float pitch = paramAkso("pitch", paramAkso(0, 12f))
                    + (hasInlet("pitch_cv") ? inAkso("pitch_cv") * keytrack : 0f)
                    + (hasInlet("mod_in") ? inAkso("mod_in") * envAmt : 0f);
            float reso = HostDspMath.clamp(
                    paramNorm("reso", paramNorm(1, 0.25f)) + (hasInlet("reso_cv") ? inNorm("reso_cv") : 0f),
                    0f, 0.98f);
            float drive = 1.0f + HostDspMath.clamp(
                    paramNorm("drive", paramNorm(2, 0f)) + (hasInlet("drive_cv") ? inNorm("drive_cv") : 0f),
                    0f, 1f) * 3.5f;
            int character = paramInt("character", 0);
            int mode = paramInt("mode", 0);

            float cutoff = HostDspMath.clamp(HostDspMath.pitchToFreq(pitch), 20f, 18000f);
            // 2x oversampled cutoff coefficient (96 kHz)
            float g = HostDspMath.clamp((float) Math.tan(Math.PI * cutoff / (HostDspMath.SR * 2.0f)), 0.001f, 0.82f);

            float[] in = inAudio(0);
            float[] out = outAudio(0);

            for (int i = 0; i < B; i++) {
                float cur = HostDspMath.softClip(in[i] * drive);
                float mid = 0.5f * (prevIn + cur);
                prevIn = cur;
                float y;
                switch (character) {
                    case 1:
                        stepKorg(mid, g, reso, mode);
                        y = stepKorg(cur, g, reso, mode);
                        break;
                    case 2:
                        stepSem(mid, g, reso, mode);
                        y = stepSem(cur, g, reso, mode);
                        break;
                    case 3:
                        stepAcid(mid, g, reso, mode);
                        y = stepAcid(cur, g, reso, mode);
                        break;
                    case 0:
                    default:
                        stepMoog(mid, g, reso, mode);
                        y = stepMoog(cur, g, reso, mode);
                        break;
                }
                out[i] = HostDspMath.softClip(y);
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class OnePoleFilterNode extends HostNode {
        private final boolean lp;
        private float state = 0f;

        OnePoleFilterNode(IAxoObjectInstance inst, boolean lp) {
            super(inst);
            this.lp = lp;
        }

        @Override
        public void process(HostPatchContext ctx) {
            float pitch = paramAkso("freq", paramAkso("pitch", paramAkso(0, 12f)))
                    + (inletCount() > 1 ? inAkso(1) : 0f);
            float cutoff = HostDspMath.clamp(HostDspMath.pitchToFreq(pitch), 10f, 20000f);
            float a = HostDspMath.clamp(1.0f - (float) Math.exp(-HostDspMath.TWO_PI * cutoff * HostDspMath.INV_SR), 0.0005f, 1.0f);
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                state += a * (in[i] - state);
                out[i] = lp ? state : (in[i] - state);
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class AllpassNode extends HostNode {
        private final float[] buf = new float[8192];
        private int idx = 0;

        AllpassNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            int maxDelay = buf.length - 2;
            int delay = HostDspMath.clampInt(attrInt("delay", attrInt("buffsize", 256)), 1, maxDelay);
            if (hasInlet("time") || hasInlet("delay")) {
                float tNorm = HostDspMath.clamp(hasInlet("time") ? inNorm("time") : inNorm("delay"), 0.001f, 0.99f);
                delay = HostDspMath.clampInt(Math.round(tNorm * delay), 1, maxDelay);
            }
            float g = HostDspMath.clamp(
                    paramNorm("gain", paramNorm("g", paramNorm(0, 0.5f)))
                            + (hasInlet("gain") ? inNorm("gain") : 0f),
                    -0.85f, 0.85f);
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                int rIdx = (idx - delay) & (buf.length - 1);
                float d = buf[rIdx];
                float v = HostDspMath.softClip(in[i] + g * d);
                buf[idx] = v;
                out[i] = d - g * v;
                idx = (idx + 1) & (buf.length - 1);
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class FdbkCombNode extends HostNode {
        private final float[] buf = new float[4096];
        private int idx = 0;
        private float dcIn = 0f, dcOut = 0f;

        FdbkCombNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            int delay = HostDspMath.clampInt(attrInt("delay", 256), 1, buf.length - 1);
            float a = HostDspMath.clamp(paramNorm("a", paramNorm(0, 0.5f)), -0.94f, 0.94f);
            float b = HostDspMath.clamp(paramNorm("b", paramNorm(1, 0.5f)), -0.98f, 0.98f);
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                int rIdx = (idx - delay) & (buf.length - 1);
                float d = buf[rIdx];
                float fb = in[i] * 0.5f + a * d;
                float dc = fb - dcIn + 0.995f * dcOut;
                dcIn = fb;
                dcOut = dc;
                float y = HostDspMath.softClip(dc);
                buf[idx] = y;
                out[i] = y * b;
                idx = (idx + 1) & (buf.length - 1);
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class DeltaNode extends HostNode {
        private float prev = 0f;

        DeltaNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                out[i] = in[i] - prev;
                prev = in[i];
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class IntegratorNode extends HostNode {
        private final boolean leaky;
        private float acc = 0f;

        IntegratorNode(IAxoObjectInstance inst, boolean leaky) {
            super(inst);
            this.leaky = leaky;
        }

        @Override
        public void process(HostPatchContext ctx) {
            float leak = leaky ? 0.995f : 0.9999f;
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                acc = HostDspMath.clamp(acc * leak + in[i] * 0.1f, -1.0f, 1.0f);
                out[i] = acc;
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class EqNode extends HostNode {
        private float low = 0f;
        private float high = 0f;

        EqNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float gLow = 1.0f + paramNorm(0, 0f);
            float gMid = 1.0f + paramNorm(1, 0f);
            float gHigh = 1.0f + paramNorm(2, 0f);
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                low += 0.04f * (in[i] - low);
                high += 0.25f * (in[i] - high);
                float mid = high - low;
                float hi = in[i] - high;
                out[i] = HostDspMath.softClip(low * gLow + mid * gMid + hi * gHigh);
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class KFilterNode extends HostNode {
        private final boolean isHp;
        private final boolean isBp;
        private float state = 0f;
        private float state2 = 0f;

        KFilterNode(IAxoObjectInstance inst, String t) {
            super(inst);
            this.isHp = t.contains("hp");
            this.isBp = t.contains("bp");
        }

        @Override
        public void process(HostPatchContext ctx) {
            float in = inAkso(0);
            float freq = HostDspMath.clamp(paramNorm("freq", paramNorm(0, 0.2f)), 0.002f, 0.95f);
            state += freq * (in - state);
            state2 += freq * (state - state2);
            if (isHp) {
                setOutAkso(0, in - state);
            } else if (isBp) {
                setOutAkso(0, state - state2);
            } else {
                setOutAkso(0, state);
            }
        }
    }
}
