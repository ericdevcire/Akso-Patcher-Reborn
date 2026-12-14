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
     * Creative Stereo Performance Looper for REBORN/fx/creative_looper.
     * Supports on-object transport buttons + CV/triggers, 5 creative modes
     * (Tape, Shimmer, Slice, Glitch, PingPong), DJ bipolar SVF filter,
     * analog tape speed inertia, clickless slice/glitch crossfades,
     * Frippertronics feedback, Start+Window micro-looping, Freeze, and O(1) Undo/Redo.
     */
    private static final class CreativeLooperNode extends HostNode {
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

        private int maxSamples = 768000;
        private int beatsBar = 4;
        private int clkPpqn = 1;
        private float[] bufL;
        private float[] bufR;
        private float[] undoL;
        private float[] undoR;

        private int state = ST_EMPTY;
        private int loopLen = 0;
        private int targetLoopLen = 768000;
        private int writePos = 0;
        private float readPos = 0.0f;
        private float readPosR = 0.0f;
        private float curSpeed = 1.0f;
        private float ppDirL = 1.0f;
        private float ppDirR = 1.0f;

        private float xfOldPos = 0.0f;
        private int xfRem = 0;

        private int undoSyncPos = 0;
        private boolean undoNeedsSync = false;
        private boolean undoAvailable = false;

        private boolean pendingStopRec = false;
        private boolean pendingOdubToggle = false;
        private int recBeatsElapsed = 0;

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

        private boolean prevRec = false;
        private boolean prevOdub = false;
        private boolean prevPlay = false;
        private boolean prevClear = false;
        private boolean prevUndo = false;
        private boolean prevTap = false;
        private boolean prevExtClk = false;
        private boolean prevExtRst = false;

        private boolean outBeatPulse = false;
        private boolean outBarPulse = false;
        private boolean outLoopPulse = false;

        private int rngState = 0x13579BDF;
        private boolean freezeActive = false;
        private float freezeStartPos = 0.0f;
        private float freezeLen = 2400.0f;
        private float freezePhase = 0.0f;

        private float subdivAcc = 0.0f;
        private boolean sliceRev = false;
        private boolean glitchActive = false;
        private float glitchStart = 0.0f;
        private float glitchLen = 1200.0f;
        private float glitchPhase = 0.0f;
        private float crushAcc = 0.0f;
        private float crushHoldL = 0.0f;
        private float crushHoldR = 0.0f;

        private float wowPhase = 0.0f;
        private float dropoutEnv = 1.0f;

        private float svfLpL = 0.0f, svfBpL = 0.0f;
        private float svfLpR = 0.0f, svfBpR = 0.0f;
        private float outGainSmooth = 0.0f;

        // Reusable scratch pair to avoid allocations in audio loop
        private float tmpReadL = 0.0f;
        private float tmpReadR = 0.0f;

        private volatile int dispBpm = 120;
        private volatile int dispBar = 1;
        private volatile int dispBeat = 1;
        private volatile boolean dispRec = false;
        private volatile boolean dispPlay = false;
        private volatile boolean dispOdub = false;

        CreativeLooperNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            String sz = attrString("size", "");
            int target = 768000;
            if (sz.contains("64s") || sz.contains("3072000")) {
                target = 3072000;
            } else if (sz.contains("32s") || sz.contains("1536000")) {
                target = 1536000;
            }
            if (bufL == null || target != maxSamples) {
                maxSamples = target;
                targetLoopLen = maxSamples;
                bufL = new float[maxSamples];
                bufR = new float[maxSamples];
                undoL = new float[maxSamples];
                undoR = new float[maxSamples];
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
            x ^= (x << 13);
            x ^= (x >>> 17);
            x ^= (x << 5);
            rngState = x;
            return x;
        }

        private float rngUnit() {
            return (xorshift32() & 0xFFFF) * (1.0f / 65536.0f);
        }

        private void readInterp(float pos) {
            if (loopLen <= 1) {
                tmpReadL = 0.0f;
                tmpReadR = 0.0f;
                return;
            }
            float flen = (float) loopLen;
            while (pos >= flen) pos -= flen;
            while (pos < 0.0f) pos += flen;
            int i0 = (int) pos;
            if (i0 >= loopLen) i0 = loopLen - 1;
            int i1 = i0 + 1;
            if (i1 >= loopLen) i1 = 0;
            float frac = pos - i0;
            tmpReadL = bufL[i0] * (1.0f - frac) + bufL[i1] * frac;
            tmpReadR = bufR[i0] * (1.0f - frac) + bufR[i1] * frac;
        }

        private void triggerJump(float oldAbsPos) {
            xfOldPos = oldAbsPos;
            xfRem = JUMP_XFADE;
        }

        private void finishInitialRecording() {
            if (writePos < 512) {
                state = ST_EMPTY;
                loopLen = 0;
                return;
            }
            loopLen = Math.min(writePos, maxSamples);

            int xf = Math.min(XFADE_LEN, loopLen / 4);
            for (int i = 0; i < xf; i++) {
                float t = (float) i / (float) xf;
                bufL[i] *= t;
                bufR[i] *= t;
                undoL[i] = bufL[i];
                undoR[i] = bufR[i];

                int e = loopLen - 1 - i;
                bufL[e] *= t;
                bufR[e] *= t;
                undoL[e] = bufL[e];
                undoR[e] = bufR[e];
            }

            readPos = 0.0f;
            readPosR = 0.0f;
            writePos = 0;
            ppDirL = 1.0f;
            ppDirR = 1.0f;
            state = ST_PLAY;
            pendingStopRec = false;
            undoNeedsSync = false;
            undoAvailable = false;
            outLoopPulse = true;
        }

        private void startRecordingNow(int bars, int syncMode) {
            state = ST_REC;
            writePos = 0;
            readPos = 0.0f;
            readPosR = 0.0f;
            recBeatsElapsed = 0;
            pendingStopRec = false;
            undoAvailable = false;
            undoNeedsSync = false;
            glitchActive = false;
            sliceRev = false;

            if (syncMode > 0) {
                int totalBeats = bars * beatsBar;
                int tlen = (int) (samplesPerBeat * totalBeats + 0.5f);
                if (tlen < 512) tlen = 512;
                if (tlen > maxSamples) tlen = maxSamples;
                targetLoopLen = tlen;
            } else {
                targetLoopLen = maxSamples;
            }
        }

        private void onBeatTick(int bars, int syncMode) {
            outBeatPulse = true;
            boolean isBarDownbeat = (curBeat == 0);
            if (isBarDownbeat) outBarPulse = true;

            if (state == ST_ARMED) {
                if (isBarDownbeat) {
                    startRecordingNow(bars, syncMode);
                }
            } else if (state == ST_REC && syncMode > 0) {
                recBeatsElapsed++;
                int totalBeats = bars * beatsBar;
                if (syncMode == 2) {
                    if (recBeatsElapsed >= totalBeats || (pendingStopRec && isBarDownbeat)) {
                        finishInitialRecording();
                    }
                } else if (pendingStopRec && isBarDownbeat) {
                    finishInitialRecording();
                }
            } else if (pendingOdubToggle && isBarDownbeat) {
                pendingOdubToggle = false;
                if (state == ST_PLAY) {
                    state = ST_OVERDUB;
                    undoAvailable = true;
                    undoNeedsSync = false;
                } else if (state == ST_OVERDUB) {
                    state = ST_PLAY;
                    undoNeedsSync = true;
                    undoSyncPos = 0;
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
            if (bufL == null) {
                init(ctx);
            }

            int syncMode = paramInt("sync", paramInt("sync_mode", 0));
            int bars = Math.max(1, paramInt("bars", 4));
            boolean quantize = paramBool("quantize", false);
            int mode = paramInt("mode", 0);

            // 1. BPM
            int paramBpm = paramInt("bpm", 120);
            if (paramBpm != lastParamBpm) {
                lastParamBpm = paramBpm;
                if (syncMode != 2) {
                    activeBpm = HostDspMath.clamp((float) paramBpm, 30.0f, 260.0f);
                    samplesPerBeat = (SR * 60.0f) / activeBpm;
                }
            }

            // 2. Tap Tempo
            boolean tapIn = inBool("tap");
            boolean tapRise = tapIn && !prevTap;
            prevTap = tapIn;
            if (tapSamplesSince < SR * 5) tapSamplesSince += B;
            if (tapRise) {
                if (tapSamplesSince >= (int) (SR * 0.22f) && tapSamplesSince <= (int) (SR * 2.2f)) {
                    tapIntervals[tapIdx] = tapSamplesSince;
                    tapIdx = (tapIdx + 1) & 3;
                    if (tapCount < 4) tapCount++;
                    float sum = 0.0f;
                    for (int i = 0; i < tapCount; i++) sum += tapIntervals[i];
                    samplesPerBeat = sum / tapCount;
                    activeBpm = HostDspMath.clamp((SR * 60.0f) / samplesPerBeat, 30.0f, 260.0f);
                } else {
                    tapCount = 0;
                    tapIdx = 0;
                }
                tapSamplesSince = 0;
                if (syncMode == 1) beatSampleAcc = 0.0f;
            }

            // 3. External Reset & Clock
            boolean rstIn = inBool("ext_rst");
            if (rstIn && !prevExtRst) {
                extClkPulseCnt = 0;
                curBeat = 0;
                curBar = 0;
                beatSampleAcc = 0.0f;
                if (syncMode == 2 && (state == ST_PLAY || state == ST_OVERDUB) && loopLen > 0) {
                    readPos = 0.0f;
                    readPosR = 0.0f;
                    outLoopPulse = true;
                }
            }
            prevExtRst = rstIn;

            boolean clkIn = inBool("ext_clk");
            boolean clkRise = clkIn && !prevExtClk;
            prevExtClk = clkIn;
            if (extClkSamplesSince < SR * 4) extClkSamplesSince += B;
            if (syncMode == 2 && clkRise) {
                if (extClkSamplesSince > 0 && extClkSamplesSince < SR * 3) {
                    if (!extClkLocked) {
                        extClkAvgInterval = extClkSamplesSince;
                        extClkLocked = true;
                    } else {
                        extClkAvgInterval = extClkAvgInterval * 0.85f + extClkSamplesSince * 0.15f;
                    }
                    samplesPerBeat = extClkAvgInterval * clkPpqn;
                    if (samplesPerBeat > 1000.0f) {
                        activeBpm = (SR * 60.0f) / samplesPerBeat;
                    }
                }
                extClkSamplesSince = 0;
                if (extClkPulseCnt == 0) onBeatTick(bars, syncMode);
                extClkPulseCnt++;
                if (extClkPulseCnt >= clkPpqn) extClkPulseCnt = 0;
            }

            // 4. Transport Triggers (UI buttons OR inlets)
            boolean recIn   = paramBool("rec", false) || inBool("rec");
            boolean odubIn  = inBool("overdub");
            boolean playIn  = paramBool("play", false) || inBool("play_stop");
            boolean clearIn = paramBool("clear", false) || inBool("clear");
            boolean undoIn  = paramBool("undo", false) || inBool("undo");

            boolean recRise   = recIn && !prevRec;
            boolean odubRise  = odubIn && !prevOdub;
            boolean playRise  = playIn && !prevPlay;
            boolean clearRise = clearIn && !prevClear;
            boolean undoRise  = undoIn && !prevUndo;

            prevRec = recIn; prevOdub = odubIn; prevPlay = playIn;
            prevClear = clearIn; prevUndo = undoIn;

            if (clearRise) {
                state = ST_EMPTY;
                loopLen = 0; writePos = 0;
                readPos = 0.0f; readPosR = 0.0f;
                undoAvailable = false; undoNeedsSync = false;
                pendingStopRec = false; pendingOdubToggle = false;
                freezeActive = false; glitchActive = false;
            }

            if (undoRise && undoAvailable && loopLen > 0) {
                float[] tmpL = bufL; bufL = undoL; undoL = tmpL;
                float[] tmpR = bufR; bufR = undoR; undoR = tmpR;
                undoNeedsSync = false;
            }

            if (playRise && loopLen > 0) {
                if (state == ST_PLAY || state == ST_OVERDUB) {
                    state = ST_STOPPED;
                    pendingOdubToggle = false;
                } else if (state == ST_STOPPED) {
                    readPos = 0.0f; readPosR = 0.0f;
                    state = ST_PLAY;
                }
            }

            if (recRise) {
                if (state == ST_EMPTY) {
                    if (syncMode > 0 && quantize) {
                        state = ST_ARMED;
                    } else {
                        startRecordingNow(bars, syncMode);
                    }
                } else if (state == ST_ARMED) {
                    state = ST_EMPTY;
                } else if (state == ST_REC) {
                    if (syncMode > 0 && quantize) pendingStopRec = true;
                    else finishInitialRecording();
                } else if (state == ST_PLAY) {
                    if (syncMode > 0 && quantize) pendingOdubToggle = true;
                    else { state = ST_OVERDUB; undoAvailable = true; undoNeedsSync = false; }
                } else if (state == ST_OVERDUB) {
                    if (syncMode > 0 && quantize) pendingOdubToggle = true;
                    else { state = ST_PLAY; undoNeedsSync = true; undoSyncPos = 0; }
                } else if (state == ST_STOPPED) {
                    readPos = 0.0f; readPosR = 0.0f;
                    state = ST_PLAY;
                }
            }

            if (odubRise && loopLen > 0) {
                if (state == ST_PLAY) {
                    if (syncMode > 0 && quantize) pendingOdubToggle = true;
                    else { state = ST_OVERDUB; undoAvailable = true; undoNeedsSync = false; }
                } else if (state == ST_OVERDUB) {
                    if (syncMode > 0 && quantize) pendingOdubToggle = true;
                    else { state = ST_PLAY; undoNeedsSync = true; undoSyncPos = 0; }
                }
            }

            // 5. Lazy Undo Sync
            if (state == ST_PLAY && undoNeedsSync && loopLen > 0) {
                int end = Math.min(undoSyncPos + 512, loopLen);
                System.arraycopy(bufL, undoSyncPos, undoL, undoSyncPos, end - undoSyncPos);
                System.arraycopy(bufR, undoSyncPos, undoR, undoSyncPos, end - undoSyncPos);
                undoSyncPos = end;
                if (undoSyncPos >= loopLen) undoNeedsSync = false;
            }

            // 6. Creative Parameters
            float chaos = HostDspMath.clamp(paramNorm("chaos", 0.3125f) + inNorm("chaos_cv"), 0.0f, 1.0f);
            float speedNorm = HostDspMath.clamp(paramNorm("speed", 0.0f) + inNorm("speed_cv"), -1.0f, 1.0f);
            float targetSpeed = (Math.abs(speedNorm) < 0.03f) ? 1.0f : (float) Math.pow(2.0, speedNorm);
            boolean isRev = paramBool("reverse", false) ^ inBool("reverse");
            if (isRev) targetSpeed = -targetSpeed;

            float startFrac = HostDspMath.clamp(paramNorm("start", 0.0f) + inNorm("start_cv"), 0.0f, 0.98f);
            float winFrac = HostDspMath.clamp(paramNorm("window", 1.0f) - inNorm("win_cv"), 0.005f, 1.0f);

            float winStart = startFrac * loopLen;
            float winLen = winFrac * loopLen;
            if (winLen < 480.0f) winLen = 480.0f;
            if (loopLen > 0 && winLen > loopLen) winLen = loopLen;

            boolean wantFreeze = (paramBool("freeze", false) || inBool("freeze"))
                    && (state == ST_PLAY || state == ST_OVERDUB) && loopLen > 0;
            if (wantFreeze && !freezeActive) {
                freezeActive = true;
                freezeStartPos = winStart + readPos;
                freezePhase = 0.0f;
                float div = (chaos < 0.25f) ? 0.5f : (chaos < 0.55f ? 0.25f : (chaos < 0.8f ? 0.125f : 0.0625f));
                freezeLen = samplesPerBeat * div;
                if (freezeLen < 240.0f) freezeLen = 240.0f;
                if (freezeLen > loopLen) freezeLen = loopLen;
            } else if (!wantFreeze && freezeActive) {
                freezeActive = false;
            }

            // Bipolar DJ SVF Filter
            float filtNorm = HostDspMath.clamp(paramNorm("filter", 0.0f), -1.0f, 1.0f);
            int filtMode = 0;
            float svfF = 0.5f;
            float svfQ = 0.72f;
            if (filtNorm < -0.03f) {
                filtMode = -1;
                float t = 1.0f + filtNorm;
                float fc = 140.0f * (float) Math.pow(95.0, t);
                svfF = Math.min(0.85f, (float) (2.0 * Math.PI * fc / SR));
                svfQ = 0.72f - (-filtNorm) * 0.22f;
            } else if (filtNorm > 0.03f) {
                filtMode = 1;
                float fc = 65.0f * (float) Math.pow(85.0, filtNorm);
                svfF = Math.min(0.85f, (float) (2.0 * Math.PI * fc / SR));
                svfQ = 0.72f - filtNorm * 0.22f;
            }

            float fbGain = HostDspMath.clamp(paramNorm("feedback", 0.906f), 0.0f, 1.0f);
            float wetMix = HostDspMath.clamp(paramNorm("mix", 0.5f), 0.0f, 1.0f);
            float dryMix = 1.0f - wetMix;

            float subdivLen = Math.max(600.0f, samplesPerBeat * (chaos > 0.6f ? 0.25f : 0.5f));

            // 7. Audio Block Processing
            float[] inL = inAudio("inL");
            float[] inR = inAudio("inR");
            float[] outL = outAudio("outL");
            float[] outR = outAudio("outR");
            float[] loopOutL = outAudio("loopL");
            float[] loopOutR = outAudio("loopR");

            for (int i = 0; i < B; i++) {
                if (syncMode == 1) {
                    beatSampleAcc += 1.0f;
                    if (beatSampleAcc >= samplesPerBeat) {
                        beatSampleAcc -= samplesPerBeat;
                        onBeatTick(bars, syncMode);
                    }
                }

                float inLf = inL[i];
                float inRf = inR[i];
                float loopLf = 0.0f;
                float loopRf = 0.0f;

                if (state == ST_REC) {
                    if (writePos < maxSamples) {
                        float sL = HostDspMath.clamp(inLf, -1.0f, 1.0f);
                        float sR = HostDspMath.clamp(inRf, -1.0f, 1.0f);
                        bufL[writePos] = sL;
                        bufR[writePos] = sR;
                        undoL[writePos] = sL;
                        undoR[writePos] = sR;
                        writePos++;
                    }
                    if ((syncMode == 1 && writePos >= targetLoopLen) || writePos >= maxSamples) {
                        finishInitialRecording();
                    }
                    outGainSmooth += (0.0f - outGainSmooth) * 0.02f;
                } else if ((state == ST_PLAY || state == ST_OVERDUB) && loopLen > 0) {
                    curSpeed += (targetSpeed - curSpeed) * 0.0045f;
                    float effSpeed = curSpeed;

                    if (mode == MD_TAPE && chaos > 0.01f) {
                        wowPhase += 0.000035f + chaos * 0.00004f;
                        if (wowPhase >= 1.0f) wowPhase -= 1.0f;
                        effSpeed *= (1.0f + fastTriSin(wowPhase) * chaos * 0.022f);
                    }

                    if ((mode == MD_SLICE || mode == MD_GLITCH) && !freezeActive && chaos > 0.04f) {
                        subdivAcc += 1.0f;
                        if (subdivAcc >= subdivLen) {
                            subdivAcc -= subdivLen;
                            float r = rngUnit();
                            if (mode == MD_SLICE) {
                                if (r < chaos * 0.85f) {
                                    triggerJump(winStart + readPos);
                                    int nSlices = (chaos > 0.55f) ? 16 : 8;
                                    int pick = (xorshift32() & 0x7FFFFFFF) % nSlices;
                                    readPos = ((float) pick / nSlices) * winLen;
                                    sliceRev = (rngUnit() < chaos * 0.45f);
                                } else {
                                    sliceRev = false;
                                }
                            } else {
                                if (r < chaos * 0.72f) {
                                    float oldAbs = winStart + readPos;
                                    triggerJump(oldAbs);
                                    glitchActive = true;
                                    glitchStart = oldAbs;
                                    glitchPhase = 0.0f;
                                    float gdiv = (rngUnit() < 0.5f) ? 0.125f : 0.0625f;
                                    glitchLen = Math.min(winLen, Math.max(180.0f, samplesPerBeat * gdiv));
                                    sliceRev = (rngUnit() < chaos * 0.5f);
                                } else {
                                    glitchActive = false;
                                    sliceRev = false;
                                }
                            }
                        }
                    } else {
                        glitchActive = false;
                        sliceRev = false;
                    }

                    float rL = 0.0f, rR = 0.0f;
                    float envXf = 1.0f;
                    float writeAbsPos = winStart + readPos;

                    if (freezeActive) {
                        readInterp(freezeStartPos + freezePhase);
                        rL = tmpReadL;
                        rR = tmpReadR;
                        if (freezePhase < 48.0f) envXf = freezePhase * (1.0f / 48.0f);
                        else if (freezePhase > freezeLen - 48.0f) envXf = (freezeLen - freezePhase) * (1.0f / 48.0f);
                        if (envXf < 0.0f) envXf = 0.0f;
                        freezePhase += Math.abs(effSpeed);
                        if (freezePhase >= freezeLen) freezePhase -= freezeLen;
                    } else if (glitchActive) {
                        float pos = glitchStart + (sliceRev ? (glitchLen - glitchPhase) : glitchPhase);
                        readInterp(pos);
                        rL = tmpReadL;
                        rR = tmpReadR;
                        if (glitchPhase < 32.0f) envXf = glitchPhase * (1.0f / 32.0f);
                        else if (glitchPhase > glitchLen - 32.0f) envXf = (glitchLen - glitchPhase) * (1.0f / 32.0f);
                        if (envXf < 0.0f) envXf = 0.0f;
                        glitchPhase += Math.abs(effSpeed);
                        if (glitchPhase >= glitchLen) glitchPhase -= glitchLen;

                        readPos += effSpeed;
                        if (readPos >= winLen) readPos -= winLen;
                        else if (readPos < 0.0f) readPos += winLen;

                        if (chaos > 0.45f) {
                            float srDiv = 1.0f + (chaos - 0.45f) * 14.0f;
                            crushAcc += 1.0f;
                            if (crushAcc >= srDiv) {
                                crushAcc -= srDiv;
                                crushHoldL = rL;
                                crushHoldR = rR;
                            }
                            rL = crushHoldL;
                            rR = crushHoldR;
                        }
                    } else if (mode == MD_PINGPONG) {
                        float posL = winStart + readPos;
                        float posR = winStart + readPosR;
                        readInterp(posL);
                        rL = tmpReadL;
                        readInterp(posR);
                        rR = tmpReadR;
                        writeAbsPos = posL;

                        float stepL = Math.abs(effSpeed) * ppDirL;
                        float stepR = Math.abs(effSpeed) * (1.0f + chaos * 0.035f) * ppDirR;
                        readPos += stepL;
                        if (readPos >= winLen - 1.0f) { readPos = winLen - 1.0f; ppDirL = -1.0f; outLoopPulse = true; }
                        else if (readPos <= 0.0f) { readPos = 0.0f; ppDirL = 1.0f; outLoopPulse = true; }

                        readPosR += stepR;
                        if (readPosR >= winLen - 1.0f) { readPosR = winLen - 1.0f; ppDirR = -1.0f; }
                        else if (readPosR <= 0.0f) { readPosR = 0.0f; ppDirR = 1.0f; }
                    } else {
                        if (winLen < loopLen) {
                            if (readPos < 96.0f) envXf = readPos * (1.0f / 96.0f);
                            else if (readPos > winLen - 96.0f) envXf = (winLen - readPos) * (1.0f / 96.0f);
                            if (envXf < 0.0f) envXf = 0.0f;
                        }
                        float absPos = winStart + readPos;
                        writeAbsPos = absPos;
                        readInterp(absPos);
                        rL = tmpReadL;
                        rR = tmpReadR;

                        if (mode == MD_SHIMMER && chaos > 0.01f) {
                            float shimRatio = (chaos > 0.72f) ? 1.4983f : 2.0f;
                            readInterp(winStart + readPosR);
                            float sh = chaos * 0.75f;
                            rL = rL * (1.0f - sh * 0.35f) + tmpReadR * sh;
                            rR = rR * (1.0f - sh * 0.35f) + tmpReadL * sh;

                            readPosR += effSpeed * shimRatio;
                            while (readPosR >= winLen) readPosR -= winLen;
                            while (readPosR < 0.0f) readPosR += winLen;
                        }

                        float step = (mode == MD_SLICE && sliceRev) ? -effSpeed : effSpeed;
                        readPos += step;
                        if (readPos >= winLen) {
                            readPos -= winLen;
                            outLoopPulse = true;
                        } else if (readPos < 0.0f) {
                            readPos += winLen;
                            outLoopPulse = true;
                        }
                    }

                    if (xfRem > 0) {
                        readInterp(xfOldPos);
                        xfOldPos += curSpeed;
                        float t = (float) xfRem * (1.0f / JUMP_XFADE);
                        rL = rL * (1.0f - t) + tmpReadL * t;
                        rR = rR * (1.0f - t) + tmpReadR * t;
                        xfRem--;
                    }

                    if (mode == MD_TAPE && chaos > 0.02f) {
                        rL = softSat(rL, chaos * 0.8f);
                        rR = softSat(rR, chaos * 0.8f);
                        if (chaos > 0.35f && (xorshift32() & 0x3FFF) == 0) {
                            dropoutEnv = 1.0f - chaos * 0.75f;
                        }
                        dropoutEnv += (1.0f - dropoutEnv) * 0.002f;
                        rL *= dropoutEnv;
                        rR *= dropoutEnv;
                    }

                    if (filtMode != 0) {
                        svfLpL += svfF * svfBpL;
                        float hpL = rL - svfLpL - svfQ * svfBpL;
                        svfBpL += svfF * hpL;
                        rL = (filtMode < 0) ? svfLpL : hpL;

                        svfLpR += svfF * svfBpR;
                        float hpR = rR - svfLpR - svfQ * svfBpR;
                        svfBpR += svfF * hpR;
                        rR = (filtMode < 0) ? svfLpR : hpR;
                    }

                    if (state == ST_OVERDUB && !freezeActive && !glitchActive) {
                        float flen = (float) loopLen;
                        while (writeAbsPos >= flen) writeAbsPos -= flen;
                        while (writeAbsPos < 0.0f) writeAbsPos += flen;
                        int widx = (int) writeAbsPos;
                        if (widx >= 0 && widx < loopLen) {
                            bufL[widx] = HostDspMath.clamp(softSat(rL * fbGain + inLf, 0.15f), -1.0f, 1.0f);
                            bufR[widx] = HostDspMath.clamp(softSat(rR * fbGain + inRf, 0.15f), -1.0f, 1.0f);
                        }
                    }

                    outGainSmooth += (1.0f - outGainSmooth) * 0.02f;
                    loopLf = rL * envXf * outGainSmooth;
                    loopRf = rR * envXf * outGainSmooth;
                } else {
                    outGainSmooth += (0.0f - outGainSmooth) * 0.02f;
                }

                float mixL = inLf * dryMix + loopLf * wetMix;
                float mixR = inRf * dryMix + loopRf * wetMix;

                loopOutL[i] = HostDspMath.clamp(loopLf, -1.0f, 1.0f);
                loopOutR[i] = HostDspMath.clamp(loopRf, -1.0f, 1.0f);
                outL[i] = HostDspMath.clamp(mixL, -1.0f, 1.0f);
                outR[i] = HostDspMath.clamp(mixR, -1.0f, 1.0f);
            }

            syncOutAudioToAkso(0);
            syncOutAudioToAkso(1);
            syncOutAudioToAkso(2);
            syncOutAudioToAkso(3);

            // 8. K-rate Outlets & Displays
            float phaseNorm = 0.0f;
            if (loopLen > 0 && winLen > 0.0f) {
                phaseNorm = readPos / winLen;
            } else if (state == ST_REC && targetLoopLen > 0) {
                phaseNorm = (float) writePos / targetLoopLen;
            }
            setOutNorm("phase", HostDspMath.clamp(phaseNorm, 0.0f, 1.0f));

            setOutBool("beat_trig", outBeatPulse); outBeatPulse = false;
            setOutBool("bar_trig", outBarPulse); outBarPulse = false;
            setOutBool("loop_trig", outLoopPulse); outLoopPulse = false;

            int bpmInt = (int) (activeBpm + 0.5f);
            setOutInt("bpm_out", bpmInt);
            setOutInt("state", state);
            setOutInt("cur_beat", curBeat + 1);
            setOutInt("cur_bar", curBar + 1);

            dispBpm = bpmInt;
            dispBar = curBar + 1;
            dispBeat = curBeat + 1;
            dispRec = (state == ST_REC || state == ST_ARMED);
            dispPlay = (state == ST_PLAY || state == ST_OVERDUB);
            dispOdub = (state == ST_OVERDUB);
        }

        @Override
        public void updateDisplays() {
            DisplayInstance<?>[] ds = getDisplays();
            if (ds.length == 0) {
                return;
            }
            for (DisplayInstance<?> d : ds) {
                try {
                    String rawName = (d.getDModel() != null) ? d.getDModel().getName() : null;
                    String name = (rawName != null) ? rawName.toLowerCase() : "";
                    if (d instanceof DisplayInstanceInt32) {
                        if (name.equals("d_bpm")) d.setValue(dispBpm);
                        else if (name.equals("d_bar")) d.setValue(dispBar);
                        else if (name.equals("d_beat")) d.setValue(dispBeat);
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
