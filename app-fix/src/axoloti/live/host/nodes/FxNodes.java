package axoloti.live.host.nodes;

import axoloti.live.host.HostDspMath;
import axoloti.live.host.HostNode;
import axoloti.live.host.HostPatchContext;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.display.DisplayInstance;
import axoloti.patch.object.display.DisplayInstanceBool32;
import axoloti.patch.object.display.DisplayInstanceInt32;

/**
 * Delays, Reverbs, Granular, Modulation FX, and NAM amp/cab emulation nodes
 * (delay/*, reverb/*, fx/*, REBORN/fx/*, REBORN/nam/*).
 */
public final class FxNodes {

    private FxNodes() {
    }

    public static HostNode create(IAxoObjectInstance inst, String t) {
        if (t.startsWith("delay/write") || t.contains("/delay/write")) {
            return new DelayWriteNode(inst);
        }
        if (t.startsWith("delay/read") || t.contains("/delay/read")) {
            return new DelayReadNode(inst);
        }
        if (t.startsWith("delay/echo")) {
            return new EchoNode(inst, t.contains("fdbk"), t.contains("mix"));
        }
        if (t.startsWith("delay/mtod")) {
            return new MtodNode(inst);
        }
        if (t.startsWith("reverb/") || t.contains("reverb") || t.contains("lmnts rev") || t.contains("diffuser") || t.contains("fdn") || t.contains("freeverb")) {
            return new Fdn4ReverbNode(inst);
        }
        if (t.contains("granular") || t.startsWith("fx/clds/")) {
            return new GranularNode(inst);
        }
        if (t.contains("tape_heads")) {
            return new TapeHeadsNode(inst);
        }
        if (t.contains("creative_looper")) {
            return new CreativeLooperNode(inst);
        }
        if (t.contains("chorus") || t.contains("ensemble") || t.contains("flanger") || t.contains("phaser")) {
            return new ChorusEnsembleNode(inst, t.contains("ensemble"));
        }
        if (t.startsWith("fx/rngs/") || t.startsWith("fx/lmnts/")) {
            return new ModalResonatorNode(inst);
        }
        if (t.startsWith("fx/wrps/")) {
            return new WarpsNode(inst);
        }
        if (t.startsWith("fx/strms/")) {
            return new StreamsNode(inst);
        }
        if (t.contains("nam/amp")) {
            return new NamAmpNode(inst);
        }
        if (t.contains("nam/cab")) {
            return new NamCabNode(inst);
        }
        if (t.startsWith("delay/") || t.startsWith("fx/delay") || t.startsWith("fx/echo")) {
            return new EchoNode(inst, true, true);
        }
        return null;
    }

    private static final class DelayWriteNode extends HostNode {
        private HostPatchContext.DelayBuffer buf;

        DelayWriteNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            int size = Math.max(256, attrInt("size", 16384));
            buf = ctx.getOrCreateDelay(instanceName, size);
        }

        @Override
        public void process(HostPatchContext ctx) {
            if (buf == null) {
                return;
            }
            float[] in = inAudio(0);
            for (int i = 0; i < B; i++) {
                buf.write(in[i]);
            }
        }
    }

    private static final class DelayReadNode extends HostNode {
        private HostPatchContext.DelayBuffer buf;

        DelayReadNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            buf = ctx.findDelay(attrString("delayname", ""));
        }

        @Override
        public void process(HostPatchContext ctx) {
            if (buf == null) {
                buf = ctx.findDelay(attrString("delayname", ""));
                if (buf == null) {
                    return;
                }
            }
            float timeNorm = HostDspMath.clamp(paramNorm("time", paramNorm(0, 0.25f)) + inNorm(0), 0.001f, 0.99f);
            float delaySamples = timeNorm * (buf.mask - 2);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                out[i] = buf.readInterp(delaySamples);
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class EchoNode extends HostNode {
        private final boolean hasFdbk;
        private final boolean hasMix;
        private float[] buf = new float[16384];
        private int mask = 16383;
        private int writePos = 0;
        private float dcIn = 0f, dcOut = 0f;

        EchoNode(IAxoObjectInstance inst, boolean hasFdbk, boolean hasMix) {
            super(inst);
            this.hasFdbk = hasFdbk;
            this.hasMix = hasMix;
        }

        @Override
        public void init(HostPatchContext ctx) {
            int delay = Math.max(64, attrInt("delaylength", 12000));
            int sz = 1;
            while (sz <= delay + 16) {
                sz <<= 1;
            }
            buf = new float[sz];
            mask = sz - 1;
        }

        @Override
        public void process(HostPatchContext ctx) {
            int delayLen = HostDspMath.clampInt(attrInt("delaylength", 12000), 16, mask - 2);
            float fdbk = hasFdbk ? HostDspMath.clamp(paramNorm("feedback", paramNorm(0, 0.4f)), -0.92f, 0.92f) : 0f;
            float mix = hasMix ? HostDspMath.clamp(paramNorm("mix", paramNorm(1, 0.5f)), 0f, 1f) : 1.0f;
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                float d = buf[(writePos - delayLen) & mask];
                float fb = in[i] + d * fdbk;
                // DC blocker inside feedback loop prevents low-frequency railing
                float y = fb - dcIn + 0.995f * dcOut;
                dcIn = fb;
                dcOut = y;
                buf[writePos] = HostDspMath.softClip(y);
                out[i] = HostDspMath.softClip(in[i] * (1.0f - mix) + d * mix);
                writePos = (writePos + 1) & mask;
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class MtodNode extends HostNode {
        MtodNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float pitch = paramAkso(0, 0f) + inAkso(0);
            float freq = HostDspMath.pitchToFreq(pitch);
            float periodNorm = HostDspMath.clamp((HostDspMath.SR / freq) / 16384.0f, 0.0005f, 1.0f);
            setOutNorm(0, periodNorm);
        }
    }

    /**
     * 4-channel Feedback Delay Network stereo reverb (reverb/fdn4, fx/rngs/reverb).
     * Uses alternating-sign orthogonal injection + per-line DC blockers + proper
     * lowpass/gain/diffusion parameter mapping for clean, high-headroom stereo tails.
     */
    private static final class Fdn4ReverbNode extends HostNode {
        private static final int[] DELAYS = {1487, 1933, 2411, 2909};
        private final float[][] lines = new float[4][];
        private final int[] pos = new int[4];
        private final float[] lp = new float[4];
        private final float[] dcIn = new float[4];
        private final float[] dcOut = new float[4];
        private final float[] h = new float[4];
        private final boolean isMiReverb;
        private final boolean isFdn4;

        Fdn4ReverbNode(IAxoObjectInstance inst) {
            super(inst);
            this.isMiReverb = typeName.contains("rngs/reverb")
                    || typeName.contains("lmnts/reverb")
                    || typeName.contains("lmnts rev");
            this.isFdn4 = typeName.startsWith("reverb/fdn4");
            for (int k = 0; k < 4; k++) {
                lines[k] = new float[DELAYS[k]];
            }
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] in0 = inAudio(0);
            float[] in1 = inletCount() > 1 ? inAudio(1) : in0;
            float[] in2 = isFdn4 && inletCount() > 2 ? inAudio(2) : null;
            float[] in3 = isFdn4 && inletCount() > 3 ? inAudio(3) : null;
            float[] out0 = outAudio(0);
            float[] out1 = outletCount() > 1 ? outAudio(1) : null;
            float[] out2 = outletCount() > 2 ? outAudio(2) : null;
            float[] out3 = outletCount() > 3 ? outAudio(3) : null;

            // Map parameters accurately for fx/rngs/reverb, fx/lmnts/reverb, reverb/fdn4, and community reverbs
            float timeCv = hasInlet("g_cv") ? inNorm("g_cv")
                    : (hasInlet("time_cv") ? inNorm("time_cv")
                    : (hasInlet("time") ? inNorm("time") : 0f));
            float gRaw = paramNorm("g", paramNorm("time", paramNorm("decay", paramNorm(0, 0.65f)))) + timeCv;
            float g = HostDspMath.clamp(gRaw, 0.05f, 0.94f);

            float lpCoeff;
            if (isMiReverb) {
                float lpCv = hasInlet("lowpass_cv") ? inNorm("lowpass_cv") : (hasInlet("lowpass") ? inNorm("lowpass") : 0f);
                float lpNorm = HostDspMath.clamp(paramNorm("lowpass", 0.65f) + lpCv, 0.05f, 0.95f);
                lpCoeff = 0.08f + lpNorm * 0.82f;
            } else {
                float damp = HostDspMath.clamp(paramNorm("damp", 0.35f), 0.05f, 0.92f);
                lpCoeff = 1.0f - damp * 0.85f;
            }

            float gainCv = hasInlet("gain_cv") ? inNorm("gain_cv") : (hasInlet("gain") ? inNorm("gain") : 0f);
            float inGain = isMiReverb
                    ? HostDspMath.clamp(paramNorm("gain", 0.65f) + gainCv, 0f, 1f)
                    : 0.75f;
            float amtCv = hasInlet("amount_cv") ? inNorm("amount_cv") : (hasInlet("amount") ? inNorm("amount") : 0f);
            float mix = HostDspMath.clamp(
                    paramNorm("amount", paramNorm("mix", paramNorm("amt", 0.45f))) + amtCv,
                    0f, 1f);

            // Scale input to preserve headroom at long decay times
            float injScale = 0.25f * inGain * (1.0f - 0.45f * g);

            for (int i = 0; i < B; i++) {
                float d0 = lines[0][pos[0]];
                float d1 = lines[1][pos[1]];
                float d2 = lines[2][pos[2]];
                float d3 = lines[3][pos[3]];

                // Orthogonal Hadamard 4x4 matrix (energy-preserving: norm = 1)
                h[0] = 0.5f * (d0 + d1 + d2 + d3);
                h[1] = 0.5f * (d0 - d1 + d2 - d3);
                h[2] = 0.5f * (d0 + d1 - d2 - d3);
                h[3] = 0.5f * (d0 - d1 - d2 + d3);

                float inj0, inj1, inj2, inj3;
                if (isFdn4) {
                    inj0 = in0[i] * injScale;
                    inj1 = in1[i] * injScale;
                    inj2 = (in2 != null ? in2[i] : 0f) * injScale;
                    inj3 = (in3 != null ? in3[i] : 0f) * injScale;
                } else {
                    // Alternating-sign stereo injection prevents constructive DC/in-phase buildup in h[0]
                    float xL = in0[i] * injScale;
                    float xR = in1[i] * injScale;
                    inj0 =  xL;
                    inj1 =  xR;
                    inj2 = -xL;
                    inj3 = -xR;
                }

                for (int k = 0; k < 4; k++) {
                    lp[k] += lpCoeff * (h[k] - lp[k]);
                    float dc = lp[k] - dcIn[k] + 0.995f * dcOut[k];
                    dcIn[k] = lp[k];
                    dcOut[k] = dc;

                    float inj = (k == 0) ? inj0 : (k == 1 ? inj1 : (k == 2 ? inj2 : inj3));
                    float feed = inj + dc * g;
                    lines[k][pos[k]] = HostDspMath.softClip(feed);
                    pos[k]++;
                    if (pos[k] >= lines[k].length) {
                        pos[k] = 0;
                    }
                }

                if (isFdn4) {
                    out0[i] = HostDspMath.softClip(d0);
                    if (out1 != null) out1[i] = HostDspMath.softClip(d1);
                    if (out2 != null) out2[i] = HostDspMath.softClip(d2);
                    if (out3 != null) out3[i] = HostDspMath.softClip(d3);
                } else {
                    float wetL = (d0 - d2) * 0.7f;
                    float wetR = (d1 - d3) * 0.7f;
                    out0[i] = HostDspMath.softClip(in0[i] * (1f - mix) + wetL * mix);
                    if (out1 != null) {
                        out1[i] = HostDspMath.softClip(in1[i] * (1f - mix) + wetR * mix);
                    }
                    if (out2 != null) out2[i] = HostDspMath.softClip(d2);
                    if (out3 != null) out3[i] = HostDspMath.softClip(d3);
                }
            }
            syncOutAudioToAkso(0);
            if (out1 != null) syncOutAudioToAkso(1);
            if (out2 != null) syncOutAudioToAkso(2);
            if (out3 != null) syncOutAudioToAkso(3);
        }
    }

    /**
     * Granular delay / cloud texture processor (REBORN/fx/granular, fx/clds/*).
     */
    private static final class GranularNode extends HostNode {
        private static final int BUF_LEN = 65536;
        private static final int MASK = BUF_LEN - 1;
        private final float[] ring = new float[BUF_LEN];
        private int writePos = 0;
        private final double[] grainPos = new double[4];
        private final double[] grainPhase = {0.0, 0.25, 0.5, 0.75};

        GranularNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] inL = inAudio(0);
            float[] inR = inletCount() > 1 ? inAudio(1) : inL;
            float[] outL = outAudio(0);
            float[] outR = outletCount() > 1 ? outAudio(1) : null;

            float posParam = HostDspMath.clamp(paramNorm("position", paramNorm("pos", paramNorm(0, 0.3f))), 0.01f, 0.95f);
            float sizeParam = HostDspMath.clamp(paramNorm("size", paramNorm(1, 0.35f)), 0.05f, 1.0f);
            float pitchParam = paramAkso("pitch", paramAkso(2, 0f));
            float mix = HostDspMath.clamp(paramNorm("mix", paramNorm("wet", paramNorm(3, 0.5f))), 0f, 1f);
            boolean freeze = paramBool("freeze", false) || (hasInlet("freeze") && inBool("freeze"));

            double speed = Math.pow(2.0, pitchParam / 12.0);
            double grainLen = 800.0 + sizeParam * 8000.0;
            double grainInc = 1.0 / grainLen;

            for (int i = 0; i < B; i++) {
                float monoIn = 0.5f * (inL[i] + inR[i]);
                if (!freeze) {
                    ring[writePos] = monoIn;
                    writePos = (writePos + 1) & MASK;
                }
                float wetL = 0f;
                float wetR = 0f;
                for (int g = 0; g < 4; g++) {
                    grainPhase[g] += grainInc;
                    if (grainPhase[g] >= 1.0) {
                        grainPhase[g] -= 1.0;
                        double offset = posParam * (BUF_LEN * 0.6) + g * 313.0;
                        grainPos[g] = (writePos - offset + BUF_LEN) % BUF_LEN;
                    }
                    double win = 0.5 * (1.0 - Math.cos(HostDspMath.TWO_PI * grainPhase[g]));
                    int idx = ((int) grainPos[g]) & MASK;
                    int idx2 = (idx + 1) & MASK;
                    double frac = grainPos[g] - Math.floor(grainPos[g]);
                    float samp = (float) ((ring[idx] * (1.0 - frac) + ring[idx2] * frac) * win);
                    if ((g & 1) == 0) {
                        wetL += samp * 0.5f;
                    } else {
                        wetR += samp * 0.5f;
                    }
                    grainPos[g] = (grainPos[g] + speed + BUF_LEN) % BUF_LEN;
                }
                outL[i] = inL[i] * (1f - mix) + wetL * mix;
                if (outR != null) {
                    outR[i] = inR[i] * (1f - mix) + wetR * mix;
                }
            }
            syncOutAudioToAkso(0);
            if (outR != null) {
                syncOutAudioToAkso(1);
            }
        }
    }

    private static final class ChorusEnsembleNode extends HostNode {
        private final boolean ensemble;
        private final float[] buf = new float[4096];
        private int wp = 0;
        private double lfo = 0.0;

        ChorusEnsembleNode(IAxoObjectInstance inst, boolean ensemble) {
            super(inst);
            this.ensemble = ensemble;
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] inL = inAudio(0);
            float[] inR = inletCount() > 1 ? inAudio(1) : inL;
            float[] outL = outAudio(0);
            float[] outR = outletCount() > 1 ? outAudio(1) : null;

            float depth = HostDspMath.clamp(paramNorm("depth", paramNorm(0, 0.4f)), 0.05f, 1.0f);
            float amount = HostDspMath.clamp(paramNorm("amount", paramNorm(1, 0.5f)), 0f, 1f);
            double rate = ensemble ? 1.8 : 0.65;

            for (int i = 0; i < B; i++) {
                buf[wp] = 0.5f * (inL[i] + inR[i]);
                double dL = 420.0 + depth * 280.0 * Math.sin(lfo * HostDspMath.TWO_PI);
                double dR = 420.0 + depth * 280.0 * Math.cos(lfo * HostDspMath.TWO_PI);
                float wL = readFrac(dL);
                float wR = readFrac(dR);
                outL[i] = inL[i] * (1f - amount * 0.5f) + wL * amount * 0.65f;
                if (outR != null) {
                    outR[i] = inR[i] * (1f - amount * 0.5f) + wR * amount * 0.65f;
                }
                wp = (wp + 1) & 4095;
                lfo = (lfo + rate * HostDspMath.INV_SR) % 1.0;
            }
            syncOutAudioToAkso(0);
            if (outR != null) {
                syncOutAudioToAkso(1);
            }
        }

        private float readFrac(double delay) {
            int d = (int) delay;
            float f = (float) (delay - d);
            int i0 = (wp - d) & 4095;
            int i1 = (wp - d - 1) & 4095;
            return buf[i0] * (1f - f) + buf[i1] * f;
        }
    }

    /**
     * Karplus-Strong / modal resonator for fx/rngs/* and fx/lmnts/*.
     */
    private static final class ModalResonatorNode extends HostNode {
        private final float[] buf = new float[4096];
        private int wp = 0;
        private float lp = 0f;
        private float dcIn = 0f, dcOut = 0f;

        ModalResonatorNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float pitch = paramAkso("pitch", paramAkso(0, 0f)) + (hasInlet("pitch") ? inAkso("pitch") : 0f);
            float damp = HostDspMath.clamp(paramNorm("damping", paramNorm("damp", 0.5f)), 0.05f, 0.98f);
            float freq = HostDspMath.clamp(HostDspMath.pitchToFreq(pitch), 30f, 4000f);
            float delaySamples = HostDspMath.clamp(HostDspMath.SR / freq, 10f, 4000f);
            float[] in = inAudio(0);
            float[] outL = outAudio(0);
            float[] outR = outletCount() > 1 ? outAudio(1) : null;

            for (int i = 0; i < B; i++) {
                int d = (int) delaySamples;
                float f = delaySamples - d;
                float r = buf[(wp - d) & 4095] * (1f - f) + buf[(wp - d - 1) & 4095] * f;
                lp += (1f - damp * 0.55f) * (r - lp);
                float dc = lp - dcIn + 0.995f * dcOut;
                dcIn = lp;
                dcOut = dc;
                float y = HostDspMath.softClip(in[i] * 0.35f + dc * (0.85f + (1f - damp) * 0.12f));
                buf[wp] = y;
                wp = (wp + 1) & 4095;
                outL[i] = y;
                if (outR != null) {
                    outR[i] = r;
                }
            }
            syncOutAudioToAkso(0);
            if (outR != null) {
                syncOutAudioToAkso(1);
            }
        }
    }

    private static final class WarpsNode extends HostNode {
        WarpsNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] a = inAudio(0);
            float[] b = inletCount() > 1 ? inAudio(1) : a;
            float timbre = HostDspMath.clamp(paramNorm("timbre", paramNorm(0, 0.5f)), 0f, 1f);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                float ring = a[i] * b[i] * 2.0f;
                float folded = (float) Math.sin((a[i] + b[i]) * (1.0f + timbre * 4.0f));
                out[i] = HostDspMath.softClip(ring * (1f - timbre) + folded * timbre);
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class StreamsNode extends HostNode {
        private float env = 0f;

        StreamsNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            boolean trig = hasInlet("excite") && inBool("excite");
            if (trig) {
                env = 1.0f;
            }
            for (int i = 0; i < B; i++) {
                env *= 0.9994f;
                out[i] = in[i] * Math.max(0.15f, env);
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class NamAmpNode extends HostNode {
        private float toneState = 0f;

        NamAmpNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float gain = 1.5f + HostDspMath.clamp(paramNorm("gain", paramNorm(0, 0.5f)), 0f, 1f) * 12.0f;
            float level = HostDspMath.clamp(paramNorm("level", paramNorm(1, 0.5f)), 0.05f, 1.5f);
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                float x = in[i] * gain;
                // Asymmetric tube-like waveshaper
                float shaped = (x >= 0f) ? (float) Math.tanh(x * 1.2) : (float) Math.tanh(x * 0.85);
                toneState += 0.25f * (shaped - toneState);
                out[i] = toneState * level;
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class NamCabNode extends HostNode {
        private float lp1 = 0f, lp2 = 0f, hp = 0f;

        NamCabNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            // Guitar cabinet resonant bandpass shaping (~90 Hz - 4.5 kHz)
            for (int i = 0; i < B; i++) {
                hp += 0.012f * (in[i] - hp);
                float highPassed = in[i] - hp;
                lp1 += 0.35f * (highPassed - lp1);
                lp2 += 0.35f * (lp1 - lp2);
                out[i] = lp2;
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class TapeHeadsNode extends HostNode {
        private static final int N_HEADS = 4;
        private static final float[] DETUNE_OFFSETS = { 0.0f, 7.0f, -5.0f, 12.0f };

        private int bufLen = 131072;
        private int bufMask = bufLen - 1;
        private float[] bufL = new float[bufLen];
        private float[] bufR = new float[bufLen];
        private int writePos = 0;
        private final double[] headPhase = { 0.0, 0.25, 0.5, 0.75 };
        private final boolean[] headActive = { true, true, true, true };
        private boolean prevTrig = false;

        TapeHeadsNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            int shift = Math.max(16, Math.min(19, attrInt("bufsize", 17)));
            int targetLen = 1 << shift;
            if (targetLen != bufLen) {
                bufLen = targetLen;
                bufMask = bufLen - 1;
                bufL = new float[bufLen];
                bufR = new float[bufLen];
                writePos = 0;
            }
        }

        private static float evalWindow(float u, float fadeAmt, float slant) {
            if (fadeAmt <= 0.002f) return 1.0f;
            float peak = HostDspMath.clamp(0.5f + slant * 0.42f, 0.05f, 0.95f);
            float att = peak * fadeAmt;
            float rel = (1.0f - peak) * fadeAmt;
            if (u < att && att > 1e-4f) {
                return 0.5f * (1.0f - (float) Math.cos(Math.PI * (u / att)));
            }
            if (u > 1.0f - rel && rel > 1e-4f) {
                return 0.5f * (1.0f - (float) Math.cos(Math.PI * ((1.0f - u) / rel)));
            }
            return 1.0f;
        }

        @Override
        public void process(HostPatchContext ctx) {
            float startNorm = HostDspMath.clamp(paramNorm("start", 0f) + (hasInlet("start_cv") ? inNorm("start_cv") : 0f), 0f, 0.98f);
            float lenNorm = HostDspMath.clamp(paramNorm("length", 0.5f) + (hasInlet("length_cv") ? inNorm("length_cv") : 0f), 0.02f, 1f);
            float speedSemi = HostDspMath.clamp((paramNorm("speed", 0f) + (hasInlet("speed_cv") ? inNorm("speed_cv") : 0f)) * 24.0f, -24f, 24f);
            float spreadNorm = HostDspMath.clamp(paramNorm("spread", 0f) + (hasInlet("spread_cv") ? inNorm("spread_cv") : 0f), 0f, 1f);
            float fadeNorm = HostDspMath.clamp(paramNorm("fade", 0.15f) + (hasInlet("fade_cv") ? inNorm("fade_cv") : 0f), 0f, 1f);
            float slantNorm = HostDspMath.clamp(paramNorm("slant", 0f), -1f, 1f);
            float fbNorm = HostDspMath.clamp(paramNorm("feedback", 0f) * 0.85f, 0f, 0.85f);
            float mixNorm = HostDspMath.clamp(paramNorm("mix", 0.5f) + (hasInlet("mix_cv") ? inNorm("mix_cv") : 0f), 0f, 1f);

            boolean recording = paramBool("rec", false) || (hasInlet("rec_in") && inBool("rec_in"));
            boolean looping = paramBool("loop", true);
            boolean rev = paramBool("reverse", false);

            boolean trig = hasInlet("trig_in") && inBool("trig_in");
            if (trig && !prevTrig) {
                for (int h = 0; h < N_HEADS; h++) {
                    double p = spreadNorm * (h * 0.25);
                    headPhase[h] = p - Math.floor(p);
                    headActive[h] = true;
                }
            }
            prevTrig = trig;

            float regLen = Math.max(512.0f, lenNorm * (bufLen - 64));
            float regStart = startNorm * bufLen;

            double[] headRatio = new double[N_HEADS];
            float[] headPanL = new float[N_HEADS];
            float[] headPanR = new float[N_HEADS];
            for (int h = 0; h < N_HEADS; h++) {
                float semi = speedSemi + DETUNE_OFFSETS[h] * spreadNorm;
                headRatio[h] = Math.pow(2.0, semi / 12.0);
                float frac = (h / 3.0f) * 2.0f - 1.0f;
                float pan = 0.5f + 0.5f * frac * spreadNorm;
                headPanL[h] = (float) Math.cos(pan * Math.PI * 0.5);
                headPanR[h] = (float) Math.sin(pan * Math.PI * 0.5);
            }

            float[] inL = hasInlet("inl") ? inAudio("inl") : inAudio(0);
            float[] inR = hasInlet("inr") ? inAudio("inr") : inL;
            float[] outL = outAudio(0);
            float[] outR = outletCount() > 1 ? outAudio(1) : outL;

            for (int i = 0; i < B; i++) {
                float dryL = inL[i];
                float dryR = inR[i];
                float wetL = 0f;
                float wetR = 0f;

                for (int h = 0; h < N_HEADS; h++) {
                    if (!looping && !headActive[h]) continue;
                    double u = headPhase[h];
                    double readOffset = rev ? ((1.0 - u) * regLen) : (u * regLen);
                    double pos = regStart + readOffset;
                    int i0 = ((int) pos) & bufMask;
                    int i1 = (i0 + 1) & bufMask;
                    float frac = (float) (pos - Math.floor(pos));
                    float sL = bufL[i0] + frac * (bufL[i1] - bufL[i0]);
                    float sR = bufR[i0] + frac * (bufR[i1] - bufR[i0]);
                    float env = evalWindow((float) u, fadeNorm, slantNorm);

                    wetL += sL * env * headPanL[h];
                    wetR += sR * env * headPanR[h];

                    u += headRatio[h] / regLen;
                    if (u >= 1.0) {
                        if (looping) {
                            u -= Math.floor(u);
                        } else {
                            u = 1.0;
                            headActive[h] = false;
                        }
                    }
                    headPhase[h] = u;
                }

                wetL *= 0.5f;
                wetR *= 0.5f;

                if (recording) {
                    writePos = (writePos + 1) & bufMask;
                    bufL[writePos] = HostDspMath.softClip(dryL + bufL[writePos] * fbNorm);
                    bufR[writePos] = HostDspMath.softClip(dryR + bufR[writePos] * fbNorm);
                }

                outL[i] = HostDspMath.softClip(dryL * (1.0f - mixNorm) + wetL * mixNorm);
                if (outR != outL) {
                    outR[i] = HostDspMath.softClip(dryR * (1.0f - mixNorm) + wetR * mixNorm);
                }
            }
            syncOutAudioToAkso(0);
            if (outletCount() > 1) {
                syncOutAudioToAkso(1);
            }
        }
    }

    /**
     * Live UI snapshot of one track in CreativeLooperNode (read by CreativeLooperMicroGraph on EDT).
     */
    public static final class LooperTrackSnapshot {
        public volatile int state;
        public volatile int mode;
        public volatile boolean synced = true;
        public volatile boolean muted = false;
        public volatile boolean reverse = false;
        public volatile boolean freeze = false;
        public volatile float phase = 0f;
        public volatile float startFrac = 0f;
        public volatile float winFrac = 1f;
        public volatile float level = 0.8125f;
        public volatile float filtNorm = 0f;
    }

    private static final java.util.Map<IAxoObjectInstance, LooperTrackSnapshot[]> LOOPER_SNAPSHOTS =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<IAxoObjectInstance, LooperTrackSnapshot[]>());
    private static final java.util.Map<IAxoObjectInstance, CreativeLooperNode> LOOPER_NODES =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<IAxoObjectInstance, CreativeLooperNode>());

    public static LooperTrackSnapshot[] getLooperSnapshots(IAxoObjectInstance inst) {
        return (inst != null) ? LOOPER_SNAPSHOTS.get(inst) : null;
    }

    public static int getLooperSelectedTrack(IAxoObjectInstance inst) {
        CreativeLooperNode n = (inst != null) ? LOOPER_NODES.get(inst) : null;
        return (n != null) ? n.getUiSelectedTrack() : 0;
    }

    public static void setLooperSelectedTrack(IAxoObjectInstance inst, int trackIdx) {
        CreativeLooperNode n = (inst != null) ? LOOPER_NODES.get(inst) : null;
        if (n != null) {
            n.setUiSelectedTrack(trackIdx);
        }
    }

    public static void toggleLooperTrackSync(IAxoObjectInstance inst, int trackIdx) {
        CreativeLooperNode n = (inst != null) ? LOOPER_NODES.get(inst) : null;
        if (n != null) {
            n.toggleTrackSync(trackIdx);
        }
    }

    public static void toggleLooperTrackMute(IAxoObjectInstance inst, int trackIdx) {
        CreativeLooperNode n = (inst != null) ? LOOPER_NODES.get(inst) : null;
        if (n != null) {
            n.toggleTrackMute(trackIdx);
        }
    }

    /**
     * 4-Track Creative Stereo Performance Looper for REBORN/fx/creative_looper.
     * Each of the 4 tracks has independent buffers + Undo, independent Sync/Desync,
     * independent Overdub/Play/Stop/Mute/Clear, and independent creative options
     * (Mode: Tape/Shimmer/Slice/Glitch/PingPong, Chaos, Speed, Reverse, Freeze,
     * Start/Window, DJ Bipolar SVF Filter, Frippertronics Feedback, Level, Pan).
     */
    private static final class CreativeLooperNode extends HostNode {
        private static final int N_TRK      = 4;
        private static final int ST_EMPTY   = 0;
        private static final int ST_ARMED   = 1;
        private static final int ST_REC     = 2;
        private static final int ST_PLAY    = 3;
        private static final int ST_OVERDUB = 4;
        private static final int ST_STOPPED = 5;

        private static final int MD_TAPE     = 0;
        private static final int MD_SHIMMER  = 1;
        private static final int MD_SLICE    = 2;
        private static final int MD_GLITCH   = 3;
        private static final int MD_PINGPONG = 4;

        private static final int XFADE_LEN  = 256;
        private static final int JUMP_XFADE = 64;
        private static final int SR = (int) HostDspMath.SR;

        private static final class Track {
            float[] bufL, bufR, undoL, undoR;
            int state = ST_EMPTY;
            int loopLen = 0;
            int targetLen = 384000;
            int writePos = 0;
            int lastFbIdx = -1;
            float readPos = 0.0f;
            float readPosR = 0.0f;
            float curSpeed = 1.0f;
            float ppDirL = 1.0f;
            float ppDirR = 1.0f;

            float xfOldPos = 0.0f;
            int xfRem = 0;

            int undoSyncPos = 0;
            boolean undoNeedsSync = false;
            boolean undoAvailable = false;
            boolean pendingStopRec = false;
            int recBeatsElapsed = 0;

            // Independent per-track creative parameters
            int mode = MD_TAPE;
            float chaos = 0.25f;
            float speedNorm = 0.0f;
            boolean reverse = false;
            boolean freeze = false;
            boolean muted = false;
            boolean synced = true;
            float startFrac = 0.0f;
            float winFrac = 1.0f;
            float filtNorm = 0.0f;
            float fbGain = 1.0f;
            float level = 0.8125f;
            float pan = 0.0f;

            // Per-track FX state
            boolean freezeActive = false;
            float freezeStart = 0.0f;
            float freezeLen = 2400.0f;
            float freezePhase = 0.0f;

            float subdivAcc = 0.0f;
            boolean sliceRev = false;
            boolean glitchActive = false;
            float glitchStart = 0.0f;
            float glitchLen = 1200.0f;
            float glitchPhase = 0.0f;
            float crushAcc = 0.0f;
            float crushHoldL = 0.0f, crushHoldR = 0.0f;

            float wowPhase = 0.0f;
            float dropoutEnv = 1.0f;
            float svfLpL = 0.0f, svfBpL = 0.0f;
            float svfLpR = 0.0f, svfBpR = 0.0f;
            float outGainSmooth = 0.0f;
        }

        private int maxSamples = 384000;
        private int beatsBar = 4;
        private int clkPpqn = 1;

        private final Track[] trk = new Track[N_TRK];
        private final LooperTrackSnapshot[] snaps = new LooperTrackSnapshot[N_TRK];
        private int masterTrk = -1;
        private int masterLoopLen = 0;
        private volatile int selTrk = 0;
        private int lastSelTrk = -1;
        private volatile int uiTrackOverride = -1;
        private int lastParamTrack = -1;

        // UI param change-detection snapshots
        private int snapMode;
        private float snapChaos, snapSpeed, snapStart, snapWindow, snapFilter, snapFeedback, snapLevel, snapPan;
        private boolean snapReverse, snapFreeze, snapMute, snapTrkSync;

        private float activeBpm = 120.0f;
        private int lastParamBpm = -1;
        private float samplesPerBeat = (SR * 60.0f) / 120.0f;
        private float beatSampleAcc = 0.0f;
        private int curBeat = 0;
        private int curBar = 0;

        private int extClkPulseCnt = 0;
        private int extClkSamplesSince = 0;
        private float extClkAvgInterval = SR / 48.0f;
        private boolean extClkLocked = false;

        private int tapSamplesSince = SR * 5;
        private final float[] tapIntervals = new float[4];
        private int tapCount = 0;
        private int tapIdx = 0;

        private boolean prevRec, prevOdub, prevPlay, prevClear, prevUndo, prevResync;
        private final boolean[] prevRecT = new boolean[N_TRK];
        private boolean prevTap, prevExtClk, prevExtRst;

        private boolean outBeatPulse, outBarPulse, outLoopPulse;
        private int rngState = 0x13579BDF;

        // Scratch arrays (zero per-block allocation)
        private final float[] tChaos = new float[N_TRK];
        private final float[] tTargetSpd = new float[N_TRK];
        private final float[] tWinStart = new float[N_TRK];
        private final float[] tWinLen = new float[N_TRK];
        private final float[] tSvfF = new float[N_TRK];
        private final float[] tSvfQ = new float[N_TRK];
        private final float[] tSubdiv = new float[N_TRK];
        private final float[] tGainL = new float[N_TRK];
        private final float[] tGainR = new float[N_TRK];
        private final int[] tFiltMode = new int[N_TRK];
        private final float[] tMono = new float[N_TRK];
        private float tmpReadL, tmpReadR;

        private volatile int dispBpm = 120;
        private volatile int dispTrk = 1;
        private volatile boolean dispRec = false;
        private volatile boolean dispPlay = false;
        private volatile boolean dispOdub = false;

        CreativeLooperNode(IAxoObjectInstance inst) {
            super(inst);
            for (int k = 0; k < N_TRK; k++) {
                trk[k] = new Track();
                snaps[k] = new LooperTrackSnapshot();
            }
            if (inst != null) {
                LOOPER_SNAPSHOTS.put(inst, snaps);
                LOOPER_NODES.put(inst, this);
            }
        }

        int getUiSelectedTrack() {
            return selTrk;
        }

        void setUiSelectedTrack(int idx) {
            int clamped = HostDspMath.clampInt(idx, 0, N_TRK - 1);
            uiTrackOverride = clamped;
            selTrk = clamped;
        }

        void toggleTrackSync(int idx) {
            int k = HostDspMath.clampInt(idx, 0, N_TRK - 1);
            trk[k].synced = !trk[k].synced;
            snaps[k].synced = trk[k].synced;
        }

        void toggleTrackMute(int idx) {
            int k = HostDspMath.clampInt(idx, 0, N_TRK - 1);
            trk[k].muted = !trk[k].muted;
            snaps[k].muted = trk[k].muted;
        }

        @Override
        public void init(HostPatchContext ctx) {
            String sz = attrString("size", "");
            int target = 384000;
            if (sz.contains("32s") || sz.contains("1536000")) {
                target = 1536000;
            } else if (sz.contains("16s") || sz.contains("768000")) {
                target = 768000;
            }
            if (trk[0].bufL == null || target != maxSamples) {
                maxSamples = target;
                for (int k = 0; k < N_TRK; k++) {
                    trk[k].bufL = new float[maxSamples];
                    trk[k].bufR = new float[maxSamples];
                    trk[k].undoL = new float[maxSamples];
                    trk[k].undoR = new float[maxSamples];
                    trk[k].targetLen = maxSamples;
                }
            }
            String bb = attrString("beats_bar", "4");
            if (bb.startsWith("3")) beatsBar = 3;
            else if (bb.startsWith("5")) beatsBar = 5;
            else if (bb.startsWith("6")) beatsBar = 6;
            else if (bb.startsWith("7")) beatsBar = 7;
            else beatsBar = 4;

            String pq = attrString("clk_ppqn", "1");
            if (pq.startsWith("24")) clkPpqn = 24;
            else if (pq.startsWith("4")) clkPpqn = 4;
            else clkPpqn = 1;
        }

        private static float softSat(float x, float drive) {
            float y = x * (1.0f + drive * 2.5f);
            return y / (1.0f + Math.abs(y) * 0.6f);
        }

        private static float fastTriSin(float ph) {
            float x = ph * 4.0f;
            if (x > 3.0f) x -= 4.0f;
            else if (x > 1.0f) x = 2.0f - x;
            return x * (1.5f - 0.5f * x * x);
        }

        private int xorshift32() {
            int x = rngState;
            x ^= (x << 13); x ^= (x >>> 17); x ^= (x << 5);
            rngState = x;
            return x;
        }

        private float rngUnit() {
            return (xorshift32() & 0xFFFF) * (1.0f / 65536.0f);
        }

        private void readInterp(Track t, float pos) {
            if (t.loopLen <= 1) { tmpReadL = 0f; tmpReadR = 0f; return; }
            float flen = (float) t.loopLen;
            while (pos >= flen) pos -= flen;
            while (pos < 0.0f) pos += flen;
            int i0 = (int) pos;
            if (i0 >= t.loopLen) i0 = t.loopLen - 1;
            int i1 = i0 + 1;
            if (i1 >= t.loopLen) i1 = 0;
            float frac = pos - i0;
            tmpReadL = t.bufL[i0] * (1.0f - frac) + t.bufL[i1] * frac;
            tmpReadR = t.bufR[i0] * (1.0f - frac) + t.bufR[i1] * frac;
        }

        private void finishRecording(int ti) {
            Track t = trk[ti];
            if (t.writePos < 512) {
                t.state = ST_EMPTY;
                t.loopLen = 0;
                return;
            }
            t.loopLen = Math.min(t.writePos, maxSamples);
            int xf = Math.min(XFADE_LEN, t.loopLen / 4);
            for (int i = 0; i < xf; i++) {
                float w = (float) i / xf;
                t.bufL[i] *= w; t.bufR[i] *= w;
                t.undoL[i] = t.bufL[i]; t.undoR[i] = t.bufR[i];
                int e = t.loopLen - 1 - i;
                t.bufL[e] *= w; t.bufR[e] *= w;
                t.undoL[e] = t.bufL[e]; t.undoR[e] = t.bufR[e];
            }
            if (t.synced && masterLoopLen <= 0) {
                masterTrk = ti;
                masterLoopLen = t.loopLen;
            }
            t.readPos = 0.0f; t.readPosR = 0.0f;
            t.writePos = 0; t.lastFbIdx = -1;
            t.ppDirL = 1.0f; t.ppDirR = 1.0f;
            t.state = ST_PLAY;
            t.pendingStopRec = false;
            t.undoNeedsSync = false;
            t.undoAvailable = false;
            if (ti == selTrk) outLoopPulse = true;
        }

        private void startRecordingNow(int ti, int bars, int syncMode) {
            Track t = trk[ti];
            t.state = ST_REC;
            t.writePos = 0; t.readPos = 0.0f; t.readPosR = 0.0f;
            t.recBeatsElapsed = 0;
            t.pendingStopRec = false;
            t.undoAvailable = false; t.undoNeedsSync = false;
            t.glitchActive = false; t.sliceRev = false;

            if (t.synced) {
                if (masterLoopLen > 0 && syncMode == 0) {
                    t.targetLen = masterLoopLen;
                } else if (syncMode > 0) {
                    int totalBeats = bars * beatsBar;
                    t.targetLen = HostDspMath.clampInt((int) (samplesPerBeat * totalBeats + 0.5f), 512, maxSamples);
                } else {
                    t.targetLen = maxSamples;
                }
            } else {
                t.targetLen = maxSamples;
            }
        }

        private void handleTrackRec(int ti, int bars, int syncMode) {
            Track t = trk[ti];
            if (t.state == ST_EMPTY) {
                if (t.synced && (syncMode > 0 || (masterLoopLen > 0 && masterTrk >= 0 && masterTrk != ti))) {
                    t.state = ST_ARMED;
                } else {
                    startRecordingNow(ti, bars, syncMode);
                }
            } else if (t.state == ST_ARMED) {
                t.state = ST_EMPTY;
            } else if (t.state == ST_REC) {
                if (t.synced && syncMode > 0) t.pendingStopRec = true;
                else finishRecording(ti);
            } else if (t.state == ST_PLAY) {
                t.state = ST_OVERDUB;
                t.undoAvailable = true;
                t.undoNeedsSync = false;
            } else if (t.state == ST_OVERDUB) {
                t.state = ST_PLAY;
                t.undoNeedsSync = true;
                t.undoSyncPos = 0;
            } else if (t.state == ST_STOPPED) {
                t.readPos = 0.0f; t.readPosR = 0.0f;
                t.state = ST_PLAY;
            }
        }

        private void onMasterWrap(int bars, int syncMode) {
            for (int k = 0; k < N_TRK; k++) {
                if (!trk[k].synced) continue;
                if (trk[k].state == ST_ARMED && syncMode == 0) {
                    startRecordingNow(k, bars, syncMode);
                } else if (trk[k].state == ST_REC && syncMode == 0 && trk[k].pendingStopRec) {
                    finishRecording(k);
                }
            }
        }

        private void onBeatTick(int bars, int syncMode) {
            outBeatPulse = true;
            boolean isBar = (curBeat == 0);
            if (isBar) outBarPulse = true;

            for (int k = 0; k < N_TRK; k++) {
                Track t = trk[k];
                if (!t.synced) continue;
                if (t.state == ST_ARMED && isBar) {
                    startRecordingNow(k, bars, syncMode);
                } else if (t.state == ST_REC && syncMode > 0) {
                    t.recBeatsElapsed++;
                    int totalBeats = bars * beatsBar;
                    if (syncMode == 2 && (t.recBeatsElapsed >= totalBeats || (t.pendingStopRec && isBar))) {
                        finishRecording(k);
                    } else if (t.pendingStopRec && isBar) {
                        finishRecording(k);
                    }
                }
            }
            curBeat++;
            if (curBeat >= beatsBar) {
                curBeat = 0;
                curBar++;
                if (curBar >= bars) curBar = 0;
            }
        }

        @Override
        public void process(HostPatchContext ctx) {
            if (trk[0].bufL == null) {
                init(ctx);
            }

            int syncMode = paramInt("sync", paramInt("sync_mode", 0));
            int bars = Math.max(1, paramInt("bars", 4));
            int pTrack = paramInt("track", -1);
            if (pTrack >= 0) {
                int clamped = HostDspMath.clampInt(pTrack, 0, N_TRK - 1);
                if (clamped != lastParamTrack) {
                    lastParamTrack = clamped;
                    uiTrackOverride = -1;
                    selTrk = clamped;
                }
            }
            if (uiTrackOverride >= 0) {
                selTrk = HostDspMath.clampInt(uiTrackOverride, 0, N_TRK - 1);
            }

            // 0. Per-Track Parameter Change Detection
            int pMode = paramInt("mode", 0);
            float pChaos = paramNorm("chaos", 0.25f);
            float pSpeed = paramNorm("speed", 0.0f);
            boolean pRev = paramBool("reverse", false);
            boolean pFrz = paramBool("freeze", false);
            boolean pMute = paramBool("mute", false);
            boolean pTrkSync = paramBool("trk_sync", true);
            float pStart = paramNorm("start", 0.0f);
            float pWin = paramNorm("window", 1.0f);
            float pFilt = paramNorm("filter", 0.0f);
            float pFb = paramNorm("feedback", 1.0f);
            float pLvl = paramNorm("level", 0.8125f);
            float pPan = paramNorm("pan", 0.0f);

            if (selTrk != lastSelTrk) {
                lastSelTrk = selTrk;
                snapMode = pMode; snapChaos = pChaos; snapSpeed = pSpeed;
                snapReverse = pRev; snapFreeze = pFrz; snapMute = pMute; snapTrkSync = pTrkSync;
                snapStart = pStart; snapWindow = pWin; snapFilter = pFilt;
                snapFeedback = pFb; snapLevel = pLvl; snapPan = pPan;
            } else {
                Track st = trk[selTrk];
                if (pMode != snapMode) { snapMode = pMode; st.mode = pMode; }
                if (pChaos != snapChaos) { snapChaos = pChaos; st.chaos = pChaos; }
                if (pSpeed != snapSpeed) { snapSpeed = pSpeed; st.speedNorm = pSpeed; }
                if (pRev != snapReverse) { snapReverse = pRev; st.reverse = pRev; }
                if (pFrz != snapFreeze) { snapFreeze = pFrz; st.freeze = pFrz; }
                if (pMute != snapMute) { snapMute = pMute; st.muted = pMute; }
                if (pTrkSync != snapTrkSync) { snapTrkSync = pTrkSync; st.synced = pTrkSync; }
                if (pStart != snapStart) { snapStart = pStart; st.startFrac = pStart; }
                if (pWin != snapWindow) { snapWindow = pWin; st.winFrac = pWin; }
                if (pFilt != snapFilter) { snapFilter = pFilt; st.filtNorm = pFilt; }
                if (pFb != snapFeedback) { snapFeedback = pFb; st.fbGain = pFb; }
                if (pLvl != snapLevel) { snapLevel = pLvl; st.level = pLvl; }
                if (pPan != snapPan) { snapPan = pPan; st.pan = pPan; }
            }

            // 1. BPM & Tap
            int paramBpm = paramInt("bpm", 120);
            if (paramBpm != lastParamBpm) {
                lastParamBpm = paramBpm;
                if (syncMode != 2) {
                    activeBpm = HostDspMath.clamp((float) paramBpm, 30.0f, 260.0f);
                    samplesPerBeat = (SR * 60.0f) / activeBpm;
                }
            }
            boolean tapIn = inBool("tap");
            if (tapSamplesSince < SR * 5) tapSamplesSince += B;
            if (tapIn && !prevTap) {
                if (tapSamplesSince >= (int) (SR * 0.22f) && tapSamplesSince <= (int) (SR * 2.2f)) {
                    tapIntervals[tapIdx] = tapSamplesSince;
                    tapIdx = (tapIdx + 1) & 3;
                    if (tapCount < 4) tapCount++;
                    float sum = 0f;
                    for (int i = 0; i < tapCount; i++) sum += tapIntervals[i];
                    samplesPerBeat = sum / tapCount;
                    activeBpm = HostDspMath.clamp((SR * 60.0f) / samplesPerBeat, 30.0f, 260.0f);
                } else { tapCount = 0; tapIdx = 0; }
                tapSamplesSince = 0;
                if (syncMode == 1) beatSampleAcc = 0f;
            }
            prevTap = tapIn;

            // 2. External Reset & Clock
            boolean rstIn = inBool("ext_rst");
            if (rstIn && !prevExtRst) {
                extClkPulseCnt = 0; curBeat = 0; curBar = 0; beatSampleAcc = 0f;
                for (int k = 0; k < N_TRK; k++) {
                    if (trk[k].synced && (trk[k].state == ST_PLAY || trk[k].state == ST_OVERDUB) && trk[k].loopLen > 0) {
                        trk[k].readPos = 0f; trk[k].readPosR = 0f;
                    }
                }
                outLoopPulse = true;
            }
            prevExtRst = rstIn;

            boolean clkIn = inBool("ext_clk");
            if (extClkSamplesSince < SR * 4) extClkSamplesSince += B;
            if (syncMode == 2 && clkIn && !prevExtClk) {
                if (extClkSamplesSince > 0 && extClkSamplesSince < SR * 3) {
                    if (!extClkLocked) { extClkAvgInterval = extClkSamplesSince; extClkLocked = true; }
                    else { extClkAvgInterval = extClkAvgInterval * 0.85f + extClkSamplesSince * 0.15f; }
                    samplesPerBeat = extClkAvgInterval * clkPpqn;
                    if (samplesPerBeat > 1000f) activeBpm = (SR * 60.0f) / samplesPerBeat;
                }
                extClkSamplesSince = 0;
                if (extClkPulseCnt == 0) onBeatTick(bars, syncMode);
                extClkPulseCnt++;
                if (extClkPulseCnt >= clkPpqn) extClkPulseCnt = 0;
            }
            prevExtClk = clkIn;

            // 3. Transport Triggers
            boolean recIn = paramBool("rec", false) || inBool("rec");
            boolean odubIn = paramBool("overdub", false) || inBool("overdub");
            boolean playIn = paramBool("play", false) || inBool("play_stop");
            boolean clearIn = paramBool("clear", false) || inBool("clear");
            boolean undoIn = paramBool("undo", false) || inBool("undo");
            boolean resyncIn = paramBool("resync", false) || inBool("resync");

            if (clearIn && !prevClear) {
                Track t = trk[selTrk];
                t.state = ST_EMPTY; t.loopLen = 0; t.writePos = 0;
                t.readPos = 0f; t.readPosR = 0f;
                t.undoAvailable = false; t.undoNeedsSync = false;
                t.pendingStopRec = false; t.freezeActive = false; t.glitchActive = false;
                if (selTrk == masterTrk) {
                    masterTrk = -1; masterLoopLen = 0;
                    for (int k = 0; k < N_TRK; k++) {
                        if (trk[k].synced && trk[k].loopLen > 0) { masterTrk = k; masterLoopLen = trk[k].loopLen; break; }
                    }
                }
            }
            if (undoIn && !prevUndo) {
                Track t = trk[selTrk];
                if (t.undoAvailable && t.loopLen > 0) {
                    float[] tmpL = t.bufL; t.bufL = t.undoL; t.undoL = tmpL;
                    float[] tmpR = t.bufR; t.bufR = t.undoR; t.undoR = tmpR;
                    t.undoNeedsSync = false;
                }
            }
            if (playIn && !prevPlay) {
                Track t = trk[selTrk];
                if (t.loopLen > 0) {
                    if (t.state == ST_PLAY || t.state == ST_OVERDUB) t.state = ST_STOPPED;
                    else if (t.state == ST_STOPPED) { t.readPos = 0f; t.readPosR = 0f; t.state = ST_PLAY; }
                }
            }
            if (recIn && !prevRec) handleTrackRec(selTrk, bars, syncMode);
            if (odubIn && !prevOdub) {
                Track t = trk[selTrk];
                if (t.loopLen > 0) {
                    if (t.state == ST_PLAY) { t.state = ST_OVERDUB; t.undoAvailable = true; t.undoNeedsSync = false; }
                    else if (t.state == ST_OVERDUB) { t.state = ST_PLAY; t.undoNeedsSync = true; t.undoSyncPos = 0; }
                }
            }
            if (resyncIn && !prevResync) {
                for (int k = 0; k < N_TRK; k++) {
                    if (trk[k].synced && trk[k].loopLen > 0) {
                        trk[k].readPos = 0f; trk[k].readPosR = 0f;
                        trk[k].ppDirL = 1f; trk[k].ppDirR = 1f;
                    }
                }
                outLoopPulse = true;
            }
            prevRec = recIn; prevOdub = odubIn; prevPlay = playIn;
            prevClear = clearIn; prevUndo = undoIn; prevResync = resyncIn;

            for (int k = 0; k < N_TRK; k++) {
                boolean r = inBool("rec" + (k + 1));
                if (r && !prevRecT[k]) handleTrackRec(k, bars, syncMode);
                prevRecT[k] = r;
            }

            // 4. Lazy Undo Sync
            for (int k = 0; k < N_TRK; k++) {
                Track t = trk[k];
                if (t.state == ST_PLAY && t.undoNeedsSync && t.loopLen > 0) {
                    int end = Math.min(t.undoSyncPos + 256, t.loopLen);
                    System.arraycopy(t.bufL, t.undoSyncPos, t.undoL, t.undoSyncPos, end - t.undoSyncPos);
                    System.arraycopy(t.bufR, t.undoSyncPos, t.undoR, t.undoSyncPos, end - t.undoSyncPos);
                    t.undoSyncPos = end;
                    if (t.undoSyncPos >= t.loopLen) t.undoNeedsSync = false;
                }
            }

            // 5. Per-track k-rate DSP coefficients
            float cvSpd = inNorm("speed_cv"), cvStart = inNorm("start_cv"), cvWin = inNorm("win_cv"), cvChaos = inNorm("chaos_cv");
            for (int k = 0; k < N_TRK; k++) {
                Track t = trk[k];
                float ch = HostDspMath.clamp(t.chaos + (k == selTrk ? cvChaos : 0f), 0f, 1f);
                tChaos[k] = ch;

                float sn = HostDspMath.clamp(t.speedNorm + (k == selTrk ? cvSpd : 0f), -1f, 1f);
                float tspd = (Math.abs(sn) < 0.03f) ? 1.0f : (float) Math.pow(2.0, sn);
                if (t.reverse ^ (k == selTrk && inBool("reverse"))) tspd = -tspd;
                tTargetSpd[k] = tspd;

                float sf = HostDspMath.clamp(t.startFrac + (k == selTrk ? cvStart : 0f), 0f, 0.98f);
                float wf = HostDspMath.clamp(t.winFrac - (k == selTrk ? cvWin : 0f), 0.005f, 1f);
                tWinStart[k] = sf * t.loopLen;
                float wl = Math.max(480f, wf * t.loopLen);
                if (t.loopLen > 0 && wl > t.loopLen) wl = t.loopLen;
                tWinLen[k] = wl;

                boolean wantFrz = (t.freeze || (k == selTrk && inBool("freeze")))
                        && (t.state == ST_PLAY || t.state == ST_OVERDUB) && t.loopLen > 0;
                if (wantFrz && !t.freezeActive) {
                    t.freezeActive = true;
                    t.freezeStart = tWinStart[k] + t.readPos;
                    t.freezePhase = 0f;
                    float div = (ch < 0.25f) ? 0.5f : (ch < 0.55f ? 0.25f : (ch < 0.8f ? 0.125f : 0.0625f));
                    t.freezeLen = Math.min(t.loopLen, Math.max(240f, samplesPerBeat * div));
                } else if (!wantFrz && t.freezeActive) {
                    t.freezeActive = false;
                }

                float fn = HostDspMath.clamp(t.filtNorm, -1f, 1f);
                if (fn < -0.03f) {
                    tFiltMode[k] = -1;
                    float fc = 140f * (float) Math.pow(95.0, 1.0f + fn);
                    tSvfF[k] = Math.min(0.85f, (float) (2.0 * Math.PI * fc / SR));
                    tSvfQ[k] = 0.72f - (-fn) * 0.22f;
                } else if (fn > 0.03f) {
                    tFiltMode[k] = 1;
                    float fc = 65f * (float) Math.pow(85.0, fn);
                    tSvfF[k] = Math.min(0.85f, (float) (2.0 * Math.PI * fc / SR));
                    tSvfQ[k] = 0.72f - fn * 0.22f;
                } else {
                    tFiltMode[k] = 0; tSvfF[k] = 0.5f; tSvfQ[k] = 0.72f;
                }

                tSubdiv[k] = Math.max(600f, samplesPerBeat * (ch > 0.6f ? 0.25f : 0.5f));
                float lvl = t.muted ? 0f : HostDspMath.clamp(t.level, 0f, 1f);
                float p = HostDspMath.clamp(t.pan, -1f, 1f);
                tGainL[k] = lvl * (p > 0f ? (1f - p * 0.85f) : 1f);
                tGainR[k] = lvl * (p < 0f ? (1f + p * 0.85f) : 1f);
            }

            float wetMix = HostDspMath.clamp(paramNorm("mix", 0.5f), 0f, 1f);
            float dryMix = 1.0f - wetMix;

            // 6. Audio Block Processing
            float[] inL = inAudio("inL");
            float[] inR = inAudio("inR");
            float[] outL = outAudio("outL");
            float[] outR = outAudio("outR");
            float[] loopOutL = outAudio("loopL");
            float[] loopOutR = outAudio("loopR");
            float[] t1Out = hasOutlet("t1") ? outAudio("t1") : null;
            float[] t2Out = hasOutlet("t2") ? outAudio("t2") : null;
            float[] t3Out = hasOutlet("t3") ? outAudio("t3") : null;
            float[] t4Out = hasOutlet("t4") ? outAudio("t4") : null;

            for (int i = 0; i < B; i++) {
                if (syncMode == 1) {
                    beatSampleAcc += 1.0f;
                    if (beatSampleAcc >= samplesPerBeat) {
                        beatSampleAcc -= samplesPerBeat;
                        onBeatTick(bars, syncMode);
                    }
                }

                float inLf = inL[i], inRf = inR[i];
                float sumL = 0f, sumR = 0f;

                for (int k = 0; k < N_TRK; k++) {
                    Track t = trk[k];
                    float trkL = 0f, trkR = 0f;

                    if (t.state == ST_REC) {
                        if (t.writePos < maxSamples) {
                            float sL = HostDspMath.clamp(inLf, -1f, 1f);
                            float sR = HostDspMath.clamp(inRf, -1f, 1f);
                            t.bufL[t.writePos] = sL; t.bufR[t.writePos] = sR;
                            t.undoL[t.writePos] = sL; t.undoR[t.writePos] = sR;
                            t.writePos++;
                        }
                        if ((t.synced && t.targetLen < maxSamples && t.writePos >= t.targetLen) || t.writePos >= maxSamples) {
                            finishRecording(k);
                        }
                        t.outGainSmooth += (0f - t.outGainSmooth) * 0.02f;
                    } else if ((t.state == ST_PLAY || t.state == ST_OVERDUB) && t.loopLen > 0) {
                        float ch = tChaos[k], wl = tWinLen[k], ws = tWinStart[k];
                        t.curSpeed += (tTargetSpd[k] - t.curSpeed) * 0.0045f;
                        float effSpeed = t.curSpeed;

                        if (t.mode == MD_TAPE && ch > 0.01f) {
                            t.wowPhase += 0.000035f + ch * 0.00004f;
                            if (t.wowPhase >= 1f) t.wowPhase -= 1f;
                            effSpeed *= (1f + fastTriSin(t.wowPhase) * ch * 0.022f);
                        }

                        if ((t.mode == MD_SLICE || t.mode == MD_GLITCH) && !t.freezeActive && ch > 0.04f) {
                            t.subdivAcc += 1f;
                            if (t.subdivAcc >= tSubdiv[k]) {
                                t.subdivAcc -= tSubdiv[k];
                                float r = rngUnit();
                                if (t.mode == MD_SLICE) {
                                    if (r < ch * 0.85f) {
                                        t.xfOldPos = ws + t.readPos; t.xfRem = JUMP_XFADE;
                                        int ns = (ch > 0.55f) ? 16 : 8;
                                        t.readPos = ((float) ((xorshift32() & 0x7FFFFFFF) % ns) / ns) * wl;
                                        t.sliceRev = (rngUnit() < ch * 0.45f);
                                    } else { t.sliceRev = false; }
                                } else {
                                    if (r < ch * 0.72f) {
                                        float oldAbs = ws + t.readPos;
                                        t.xfOldPos = oldAbs; t.xfRem = JUMP_XFADE;
                                        t.glitchActive = true; t.glitchStart = oldAbs; t.glitchPhase = 0f;
                                        float gl = samplesPerBeat * ((rngUnit() < 0.5f) ? 0.125f : 0.0625f);
                                        t.glitchLen = Math.min(wl, Math.max(180f, gl));
                                        t.sliceRev = (rngUnit() < ch * 0.5f);
                                    } else { t.glitchActive = false; t.sliceRev = false; }
                                }
                            }
                        } else { t.glitchActive = false; t.sliceRev = false; }

                        float rL = 0f, rR = 0f, envXf = 1f;
                        float writeAbs = ws + t.readPos;
                        boolean wrapped = false;

                        if (t.freezeActive) {
                            readInterp(t, t.freezeStart + t.freezePhase);
                            rL = tmpReadL; rR = tmpReadR;
                            if (t.freezePhase < 48f) envXf = t.freezePhase * (1f / 48f);
                            else if (t.freezePhase > t.freezeLen - 48f) envXf = (t.freezeLen - t.freezePhase) * (1f / 48f);
                            if (envXf < 0f) envXf = 0f;
                            t.freezePhase += Math.abs(effSpeed);
                            if (t.freezePhase >= t.freezeLen) t.freezePhase -= t.freezeLen;
                        } else if (t.glitchActive) {
                            float pos = t.glitchStart + (t.sliceRev ? (t.glitchLen - t.glitchPhase) : t.glitchPhase);
                            readInterp(t, pos);
                            rL = tmpReadL; rR = tmpReadR;
                            if (t.glitchPhase < 32f) envXf = t.glitchPhase * (1f / 32f);
                            else if (t.glitchPhase > t.glitchLen - 32f) envXf = (t.glitchLen - t.glitchPhase) * (1f / 32f);
                            if (envXf < 0f) envXf = 0f;
                            t.glitchPhase += Math.abs(effSpeed);
                            if (t.glitchPhase >= t.glitchLen) t.glitchPhase -= t.glitchLen;
                            t.readPos += effSpeed;
                            if (t.readPos >= wl) { t.readPos -= wl; wrapped = true; }
                            else if (t.readPos < 0f) { t.readPos += wl; wrapped = true; }
                            if (ch > 0.45f) {
                                float srDiv = 1f + (ch - 0.45f) * 14f;
                                t.crushAcc += 1f;
                                if (t.crushAcc >= srDiv) { t.crushAcc -= srDiv; t.crushHoldL = rL; t.crushHoldR = rR; }
                                rL = t.crushHoldL; rR = t.crushHoldR;
                            }
                        } else if (t.mode == MD_PINGPONG) {
                            readInterp(t, ws + t.readPos); rL = tmpReadL;
                            readInterp(t, ws + t.readPosR); rR = tmpReadR;
                            t.readPos += Math.abs(effSpeed) * t.ppDirL;
                            if (t.readPos >= wl - 1f) { t.readPos = wl - 1f; t.ppDirL = -1f; wrapped = true; }
                            else if (t.readPos <= 0f) { t.readPos = 0f; t.ppDirL = 1f; wrapped = true; }
                            t.readPosR += Math.abs(effSpeed) * (1f + ch * 0.035f) * t.ppDirR;
                            if (t.readPosR >= wl - 1f) { t.readPosR = wl - 1f; t.ppDirR = -1f; }
                            else if (t.readPosR <= 0f) { t.readPosR = 0f; t.ppDirR = 1f; }
                        } else {
                            if (wl < t.loopLen) {
                                if (t.readPos < 96f) envXf = t.readPos * (1f / 96f);
                                else if (t.readPos > wl - 96f) envXf = (wl - t.readPos) * (1f / 96f);
                                if (envXf < 0f) envXf = 0f;
                            }
                            readInterp(t, writeAbs); rL = tmpReadL; rR = tmpReadR;
                            if (t.mode == MD_SHIMMER && ch > 0.01f) {
                                float sr = (ch > 0.72f) ? 1.4983f : 2.0f;
                                readInterp(t, ws + t.readPosR);
                                float sh = ch * 0.75f;
                                rL = rL * (1f - sh * 0.35f) + tmpReadR * sh;
                                rR = rR * (1f - sh * 0.35f) + tmpReadL * sh;
                                t.readPosR += effSpeed * sr;
                                while (t.readPosR >= wl) t.readPosR -= wl;
                                while (t.readPosR < 0f) t.readPosR += wl;
                            }
                            float step = (t.mode == MD_SLICE && t.sliceRev) ? -effSpeed : effSpeed;
                            t.readPos += step;
                            if (t.readPos >= wl) { t.readPos -= wl; wrapped = true; }
                            else if (t.readPos < 0f) { t.readPos += wl; wrapped = true; }
                        }

                        if (wrapped) {
                            if (k == selTrk) outLoopPulse = true;
                            if (k == masterTrk) onMasterWrap(bars, syncMode);
                        }

                        if (t.xfRem > 0) {
                            readInterp(t, t.xfOldPos);
                            t.xfOldPos += t.curSpeed;
                            float w = (float) t.xfRem * (1f / JUMP_XFADE);
                            rL = rL * (1f - w) + tmpReadL * w;
                            rR = rR * (1f - w) + tmpReadR * w;
                            t.xfRem--;
                        }

                        if (t.mode == MD_TAPE && ch > 0.02f) {
                            rL = softSat(rL, ch * 0.8f);
                            rR = softSat(rR, ch * 0.8f);
                            if (ch > 0.35f && (xorshift32() & 0x3FFF) == 0) t.dropoutEnv = 1f - ch * 0.75f;
                            t.dropoutEnv += (1f - t.dropoutEnv) * 0.002f;
                            rL *= t.dropoutEnv; rR *= t.dropoutEnv;
                        }

                        if (tFiltMode[k] != 0) {
                            float sf = tSvfF[k], sq = tSvfQ[k];
                            t.svfLpL += sf * t.svfBpL;
                            float hpL = rL - t.svfLpL - sq * t.svfBpL;
                            t.svfBpL += sf * hpL;
                            rL = (tFiltMode[k] < 0) ? t.svfLpL : hpL;

                            t.svfLpR += sf * t.svfBpR;
                            float hpR = rR - t.svfLpR - sq * t.svfBpR;
                            t.svfBpR += sf * hpR;
                            rR = (tFiltMode[k] < 0) ? t.svfLpR : hpR;
                        }

                        if ((t.state == ST_OVERDUB || (t.state == ST_PLAY && t.fbGain < 0.995f))
                                && !t.freezeActive && !t.glitchActive) {
                            float flen = (float) t.loopLen;
                            while (writeAbs >= flen) writeAbs -= flen;
                            while (writeAbs < 0f) writeAbs += flen;
                            int widx = (int) writeAbs;
                            if (widx >= 0 && widx < t.loopLen && widx != t.lastFbIdx) {
                                t.lastFbIdx = widx;
                                if (t.state == ST_OVERDUB) {
                                    t.bufL[widx] = HostDspMath.clamp(softSat(rL * t.fbGain + inLf, 0.15f), -1f, 1f);
                                    t.bufR[widx] = HostDspMath.clamp(softSat(rR * t.fbGain + inRf, 0.15f), -1f, 1f);
                                } else {
                                    t.undoAvailable = true; t.undoNeedsSync = false;
                                    t.bufL[widx] *= t.fbGain;
                                    t.bufR[widx] *= t.fbGain;
                                }
                            }
                        }

                        t.outGainSmooth += (1f - t.outGainSmooth) * 0.02f;
                        trkL = rL * envXf * t.outGainSmooth * tGainL[k];
                        trkR = rR * envXf * t.outGainSmooth * tGainR[k];
                    } else {
                        t.outGainSmooth += (0f - t.outGainSmooth) * 0.02f;
                    }

                    sumL += trkL;
                    sumR += trkR;
                    tMono[k] = 0.5f * (trkL + trkR);
                }

                float wetL = softSat(sumL, 0f);
                float wetR = softSat(sumR, 0f);
                loopOutL[i] = HostDspMath.clamp(wetL, -1f, 1f);
                loopOutR[i] = HostDspMath.clamp(wetR, -1f, 1f);
                outL[i] = HostDspMath.clamp(inLf * dryMix + wetL * wetMix, -1f, 1f);
                outR[i] = HostDspMath.clamp(inRf * dryMix + wetR * wetMix, -1f, 1f);
                if (t1Out != null) t1Out[i] = HostDspMath.clamp(tMono[0], -1f, 1f);
                if (t2Out != null) t2Out[i] = HostDspMath.clamp(tMono[1], -1f, 1f);
                if (t3Out != null) t3Out[i] = HostDspMath.clamp(tMono[2], -1f, 1f);
                if (t4Out != null) t4Out[i] = HostDspMath.clamp(tMono[3], -1f, 1f);
            }

            syncOutAudioToAkso(0); syncOutAudioToAkso(1);
            syncOutAudioToAkso(2); syncOutAudioToAkso(3);
            if (t1Out != null) syncOutAudioToAkso(4);
            if (t2Out != null) syncOutAudioToAkso(5);
            if (t3Out != null) syncOutAudioToAkso(6);
            if (t4Out != null) syncOutAudioToAkso(7);

            // 7. K-rate Outlets, Displays & Live 4-Track UI Snapshots
            Track st = trk[selTrk];
            float selPhase = 0f;
            if (st.loopLen > 0 && tWinLen[selTrk] > 0f) selPhase = st.readPos / tWinLen[selTrk];
            else if (st.state == ST_REC && st.targetLen > 0) selPhase = (float) st.writePos / st.targetLen;
            setOutNorm("phase", HostDspMath.clamp(selPhase, 0f, 1f));

            setOutBool("beat_trig", outBeatPulse); outBeatPulse = false;
            setOutBool("bar_trig", outBarPulse); outBarPulse = false;
            setOutBool("loop_trig", outLoopPulse); outLoopPulse = false;

            int bpmInt = (int) (activeBpm + 0.5f);
            setOutInt("bpm_out", bpmInt);
            setOutInt("state", st.state);

            dispBpm = bpmInt;
            dispTrk = selTrk + 1;
            dispRec = (st.state == ST_REC || st.state == ST_ARMED);
            dispPlay = (st.state == ST_PLAY || st.state == ST_OVERDUB);
            dispOdub = (st.state == ST_OVERDUB);

            for (int k = 0; k < N_TRK; k++) {
                Track t = trk[k];
                LooperTrackSnapshot s = snaps[k];
                s.state = t.state;
                s.mode = t.mode;
                s.synced = t.synced;
                s.muted = t.muted;
                s.reverse = t.reverse;
                s.freeze = t.freezeActive;
                s.startFrac = t.startFrac;
                s.winFrac = t.winFrac;
                s.level = t.level;
                s.filtNorm = t.filtNorm;
                if (t.loopLen > 0 && tWinLen[k] > 0f) s.phase = HostDspMath.clamp(t.readPos / tWinLen[k], 0f, 1f);
                else if (t.state == ST_REC && t.targetLen > 0) s.phase = HostDspMath.clamp((float) t.writePos / t.targetLen, 0f, 1f);
                else s.phase = 0f;
            }
        }

        private boolean hasOutlet(String name) {
            // Check if named outlet exists on this instance
            if (instance instanceof axoloti.patch.object.AxoObjectInstance) {
                for (axoloti.patch.object.outlet.OutletInstance oi : ((axoloti.patch.object.AxoObjectInstance) instance).getOutletInstances()) {
                    if (name.equalsIgnoreCase(oi.getName())) return true;
                }
            }
            return false;
        }

        @Override
        public void updateDisplays() {
            DisplayInstance<?>[] ds = getDisplays();
            if (ds.length == 0) return;
            for (DisplayInstance<?> d : ds) {
                try {
                    String rawName = (d.getDModel() != null) ? d.getDModel().getName() : null;
                    String name = (rawName != null) ? rawName.toLowerCase() : "";
                    if (d instanceof DisplayInstanceInt32) {
                        if (name.equals("d_bpm")) d.setValue(dispBpm);
                        else if (name.equals("d_trk")) d.setValue(dispTrk);
                        else if (name.equals("d_t1")) d.setValue(snaps[0].state);
                        else if (name.equals("d_t2")) d.setValue(snaps[1].state);
                        else if (name.equals("d_t3")) d.setValue(snaps[2].state);
                        else if (name.equals("d_t4")) d.setValue(snaps[3].state);
                    } else if (d instanceof DisplayInstanceBool32) {
                        if (name.equals("d_rec")) d.setValue(dispRec ? 1 : 0);
                        else if (name.equals("d_play")) d.setValue(dispPlay ? 1 : 0);
                        else if (name.equals("d_odub")) d.setValue(dispOdub ? 1 : 0);
                    }
                } catch (Throwable ignored) {
                }
            }
        }
    }
}
