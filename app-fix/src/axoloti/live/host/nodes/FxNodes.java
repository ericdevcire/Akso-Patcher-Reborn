package axoloti.live.host.nodes;

import axoloti.live.host.HostDspMath;
import axoloti.live.host.HostNode;
import axoloti.live.host.HostPatchContext;
import axoloti.patch.object.IAxoObjectInstance;

/**
 * Delays, Reverbs, Granular, Modulation FX, and NAM amp/cab emulation nodes
 * (delay/*, reverb/*, fx/*, aksofix/fx/*, aksofix/nam/*).
 */
public final class FxNodes {

    private FxNodes() {
    }

    public static HostNode create(IAxoObjectInstance inst, String t) {
        if (t.startsWith("delay/write")) {
            return new DelayWriteNode(inst);
        }
        if (t.startsWith("delay/read")) {
            return new DelayReadNode(inst);
        }
        if (t.startsWith("delay/echo")) {
            return new EchoNode(inst, t.contains("fdbk"), t.contains("mix"));
        }
        if (t.startsWith("delay/mtod")) {
            return new MtodNode(inst);
        }
        if (t.startsWith("reverb/") || t.contains("rngs/reverb")) {
            return new Fdn4ReverbNode(inst);
        }
        if (t.contains("granular") || t.startsWith("fx/clds/")) {
            return new GranularNode(inst);
        }
        if (t.contains("rngs/chorus") || t.contains("rngs/ensemble")) {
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
            float fdbk = hasFdbk ? HostDspMath.clamp(paramNorm("feedback", paramNorm(0, 0.4f)), -0.95f, 0.95f) : 0f;
            float mix = hasMix ? HostDspMath.clamp(paramNorm("mix", paramNorm(1, 0.5f)), 0f, 1f) : 1.0f;
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                float d = buf[(writePos - delayLen) & mask];
                buf[writePos] = HostDspMath.softClip(in[i] + d * fdbk);
                out[i] = in[i] * (1.0f - mix) + d * mix;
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
     */
    private static final class Fdn4ReverbNode extends HostNode {
        private static final int[] DELAYS = {1487, 1933, 2411, 2909};
        private final float[][] lines = new float[4][];
        private final int[] pos = new int[4];
        private final float[] lp = new float[4];

        Fdn4ReverbNode(IAxoObjectInstance inst) {
            super(inst);
            for (int k = 0; k < 4; k++) {
                lines[k] = new float[DELAYS[k]];
            }
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] inL = inAudio(0);
            float[] inR = inletCount() > 1 ? inAudio(1) : inL;
            float[] outL = outAudio(0);
            float[] outR = outletCount() > 1 ? outAudio(1) : null;

            float g = HostDspMath.clamp(paramNorm("g", paramNorm("time", paramNorm(0, 0.65f))), 0.05f, 0.96f);
            float damp = HostDspMath.clamp(paramNorm("damp", paramNorm(1, 0.35f)), 0.05f, 0.95f);
            float mix = HostDspMath.clamp(paramNorm("amount", paramNorm("mix", 0.45f)), 0f, 1f);

            for (int i = 0; i < B; i++) {
                float d0 = lines[0][pos[0]];
                float d1 = lines[1][pos[1]];
                float d2 = lines[2][pos[2]];
                float d3 = lines[3][pos[3]];

                // Hadamard 4x4 orthogonal mixing matrix (scaled by 0.5)
                float h0 = 0.5f * (d0 + d1 + d2 + d3);
                float h1 = 0.5f * (d0 - d1 + d2 - d3);
                float h2 = 0.5f * (d0 + d1 - d2 - d3);
                float h3 = 0.5f * (d0 - d1 - d2 + d3);

                float[] h = {h0, h1, h2, h3};
                for (int k = 0; k < 4; k++) {
                    lp[k] += (1.0f - damp) * (h[k] - lp[k]);
                    float feed = ((k & 1) == 0 ? inL[i] : inR[i]) * 0.5f + lp[k] * g;
                    lines[k][pos[k]] = HostDspMath.softClip(feed);
                    pos[k]++;
                    if (pos[k] >= lines[k].length) {
                        pos[k] = 0;
                    }
                }

                float wetL = (d0 + d2) * 0.5f;
                float wetR = (d1 + d3) * 0.5f;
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

    /**
     * Granular delay / cloud texture processor (aksofix/fx/granular, fx/clds/*).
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
                lp += (1f - damp * 0.6f) * (r - lp);
                float y = HostDspMath.softClip(in[i] * 0.6f + lp * (0.85f + damp * 0.135f));
                buf[wp] = y;
                wp = (wp + 1) & 4095;
                outL[i] = y;
                if (outR != null) {
                    outR[i] = r;
                }
            }
            syncOutAudioToAkso(0);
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
}
