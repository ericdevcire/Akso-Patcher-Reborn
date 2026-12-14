package axoloti.live.host.nodes;

import axoloti.live.host.HostDspMath;
import axoloti.live.host.HostNode;
import axoloti.live.host.HostPatchContext;
import axoloti.patch.object.IAxoObjectInstance;

/**
 * Mixers, VCA/Gain, Pan/Spatial, Dynamics, and Distortion/Waveshaper nodes
 * (mix/*, gain/*, spat/*, dyn/*, dist/*).
 */
public final class MixDynDistNodes {

    private MixDynDistNodes() {
    }

    public static HostNode create(IAxoObjectInstance inst, String t) {
        if (t.startsWith("mix/xfade")) {
            return new XfadeNode(inst);
        }
        if (t.startsWith("mix/")) {
            return new MixerNode(inst, t.contains(" sq"));
        }
        if (t.startsWith("gain/vca")) {
            return new VcaNode(inst);
        }
        if (t.startsWith("gain/")) {
            return new VcaNode(inst);
        }
        if (t.startsWith("spat/pan")) {
            return new PanNode(inst);
        }
        if (t.startsWith("dyn/comp") || t.startsWith("dyn/limit") || t.startsWith("fx/comp")) {
            return new CompressorNode(inst);
        }
        if (t.startsWith("dist/soft") || t.startsWith("dist/inf") || t.startsWith("dist/hardclip")) {
            return new DistNode(inst, t.contains("hardclip"), t.contains("inf"));
        }
        if (t.startsWith("dist/rectifier")) {
            return new RectifierNode(inst, t.contains("full"));
        }
        if (t.startsWith("dist/slew")) {
            return new SlewNode(inst);
        }
        if (t.startsWith("dist/samplehold")) {
            return new SampleHoldNode(inst);
        }
        if (t.startsWith("dist/schmitttrigger")) {
            return new SchmittNode(inst);
        }
        if (t.startsWith("dist/")) {
            return new DistNode(inst, false, false);
        }
        return null;
    }

    private static final class MixerNode extends HostNode {
        private final boolean squared;

        MixerNode(IAxoObjectInstance inst, boolean squared) {
            super(inst);
            this.squared = squared;
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] out = outAudio(0);
            if (hasInlet("bus_in")) {
                System.arraycopy(inAudio("bus_in"), 0, out, 0, B);
            } else {
                for (int i = 0; i < B; i++) {
                    out[i] = 0f;
                }
            }
            float kSum = hasInlet("bus_in") ? inAkso("bus_in") : 0f;
            for (int ch = 1; ch <= 8; ch++) {
                String inName = "in" + ch;
                if (!hasInlet(inName)) {
                    continue;
                }
                float g = paramNorm("gain" + ch, paramNorm(ch - 1, 0.5f));
                String cvName = "gain" + ch + "_cv";
                if (hasInlet(cvName)) {
                    g = HostDspMath.clamp(g + inNorm(cvName), 0f, 1f);
                }
                if (squared) {
                    g = g * g;
                }
                float[] in = inAudio(inName);
                for (int i = 0; i < B; i++) {
                    out[i] += in[i] * g;
                }
                kSum += inAkso(inName) * g;
            }
            syncOutAudioToAkso(0);
            if (Math.abs(out[0]) < 1e-7f && Math.abs(kSum) > 1e-7f) {
                setOutAkso(0, kSum);
            }
        }
    }

    private static final class XfadeNode extends HostNode {
        XfadeNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] i1 = inAudio(0);
            float[] i2 = inAudio(1);
            float c = HostDspMath.clamp(inNorm(2), 0f, 1f);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                out[i] = i1[i] * (1.0f - c) + i2[i] * c;
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class VcaNode extends HostNode {
        private float prevGain = 0f;

        VcaNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] a = hasInlet("a") ? inAudio("a") : inAudio(0);
            float targetGain = hasInlet("v") ? inNorm("v") : (inletCount() > 1 ? inNorm(1) : paramNorm(0, 1.0f));
            float[] out = outAudio(0);
            float step = (targetGain - prevGain) / B;
            float g = prevGain;
            for (int i = 0; i < B; i++) {
                g += step;
                out[i] = a[i] * g;
            }
            prevGain = targetGain;
            syncOutAudioToAkso(0);
        }
    }

    private static final class PanNode extends HostNode {
        PanNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] in = inAudio(0);
            float pan = HostDspMath.clamp(
                    paramNorm("c", paramNorm(0, 0f)) + (inletCount() > 1 ? inNorm(1) : 0f),
                    -1f, 1f);
            float angle = (pan * 0.5f + 0.5f) * (float) (Math.PI * 0.5);
            float gL = (float) Math.cos(angle);
            float gR = (float) Math.sin(angle);
            float[] l = outAudio(0);
            float[] r = outAudio(1);
            for (int i = 0; i < B; i++) {
                l[i] = in[i] * gL;
                r[i] = in[i] * gR;
            }
            syncOutAudioToAkso(0);
            syncOutAudioToAkso(1);
        }
    }

    private static final class CompressorNode extends HostNode {
        private float env = 0f;

        CompressorNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float thresh = HostDspMath.clamp(paramNorm("tresh", paramNorm(0, 0.5f)), 0.02f, 1f);
            float ratio = 1.0f + HostDspMath.clamp(paramNorm("ratio", paramNorm(1, 0.5f)), 0f, 1f) * 10.0f;
            float makeup = 1.0f + HostDspMath.clamp(paramNorm("gain", paramNorm(2, 0.2f)), 0f, 1f) * 2.0f;
            float[] in = inAudio(0);
            float[] out = outAudio(0);

            for (int i = 0; i < B; i++) {
                float a = Math.abs(in[i]);
                env += (a > env ? 0.02f : 0.0005f) * (a - env);
                float gain = 1.0f;
                if (env > thresh) {
                    float over = env / thresh;
                    gain = (float) Math.pow(over, (1.0f / ratio) - 1.0f);
                }
                out[i] = HostDspMath.softClip(in[i] * gain * makeup);
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class DistNode extends HostNode {
        private final boolean hard;
        private final boolean inf;

        DistNode(IAxoObjectInstance inst, boolean hard, boolean inf) {
            super(inst);
            this.hard = hard;
            this.inf = inf;
        }

        @Override
        public void process(HostPatchContext ctx) {
            // dist/soft and dist/hardclip have 0 params (unity-gain soft/hard clippers, often inside reverb feedback loops)
            float drive = (paramCount() == 0 && !inf)
                    ? 1.0f
                    : 1.0f + Math.abs(paramNorm(0, 0.3f)) * (inf ? 25.0f : 6.0f);
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                float x = in[i] * drive;
                out[i] = hard ? HostDspMath.clamp(x, -1f, 1f) : HostDspMath.softClip(x);
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class RectifierNode extends HostNode {
        private final boolean full;

        RectifierNode(IAxoObjectInstance inst, boolean full) {
            super(inst);
            this.full = full;
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                out[i] = full ? Math.abs(in[i]) : Math.max(0f, in[i]);
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class SlewNode extends HostNode {
        private float state = 0f;

        SlewNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float maxDelta = 0.002f + HostDspMath.clamp(paramNorm(0, 0.5f), 0f, 1f) * 0.2f;
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                float diff = HostDspMath.clamp(in[i] - state, -maxDelta, maxDelta);
                state += diff;
                out[i] = state;
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class SampleHoldNode extends HostNode {
        private float held = 0f;
        private boolean prevTrig = false;

        SampleHoldNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] in = inAudio(0);
            float[] trig = inletCount() > 1 ? inAudio(1) : null;
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                boolean t = trig != null ? (trig[i] > 0f) : inBool(1);
                if (t && !prevTrig) {
                    held = in[i];
                }
                prevTrig = t;
                out[i] = held;
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class SchmittNode extends HostNode {
        private float state = -1f;

        SchmittNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float hyst = Math.max(0.01f, paramNorm(0, 0.2f));
            float[] in = inAudio(0);
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                if (in[i] > hyst) {
                    state = 1f;
                } else if (in[i] < -hyst) {
                    state = -1f;
                }
                out[i] = state;
            }
            syncOutAudioToAkso(0);
        }
    }
}
