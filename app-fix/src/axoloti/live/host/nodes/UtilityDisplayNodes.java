package axoloti.live.host.nodes;

import axoloti.live.host.HostDspMath;
import axoloti.live.host.HostNode;
import axoloti.live.host.HostPatchContext;
import axoloti.patch.object.IAxoObjectInstance;
import java.io.File;
import java.util.Random;
import java.util.concurrent.atomic.AtomicInteger;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;

/**
 * Controls, Math, Logic, Conversion, Selectors, Mux/Demux, Random, Timer,
 * Tables, Wave players, Displays, and Patch/Subpatch I/O nodes.
 */
public final class UtilityDisplayNodes {

    private UtilityDisplayNodes() {
    }

    public static HostNode create(IAxoObjectInstance inst, String t) {
        // Patch / Subpatch I/O
        if (t.startsWith("patch/inlet")) {
            return new SubpatchInletNode(inst);
        }
        if (t.startsWith("patch/outlet")) {
            return new SubpatchOutletNode(inst);
        }
        if (t.startsWith("patch/polyindex")) {
            return new PolyIndexNode(inst);
        }
        if (t.startsWith("patch/cyclecounter")) {
            return new CycleCounterNode(inst);
        }
        if (t.startsWith("patch/")) {
            return new NoOpNode(inst);
        }

        // Displays
        if (t.startsWith("disp/scope") || t.startsWith("disp/kscope")) {
            return new ScopeDisplayNode(inst, t.startsWith("disp/kscope"));
        }
        if (t.startsWith("disp/vu")) {
            return new VuDisplayNode(inst);
        }
        if (t.startsWith("disp/bool")) {
            return new BoolDisplayNode(inst);
        }
        if (t.startsWith("disp/i") || t.startsWith("disp/hex") || t.startsWith("disp/note")) {
            return new IntDisplayNode(inst);
        }
        if (t.startsWith("disp/")) {
            return new FracDisplayNode(inst);
        }

        // Controls & Constants
        if (t.contains("automation")) {
            return new AutomationNode(inst);
        }
        if (t.startsWith("ctrl/toggle") || t.startsWith("ctrl/button")) {
            return new CtrlBoolNode(inst);
        }
        if (t.startsWith("ctrl/i")) {
            return new CtrlIntNode(inst);
        }
        if (t.startsWith("ctrl/")) {
            return new CtrlFracNode(inst);
        }
        if (t.startsWith("const/")) {
            return new ConstNode(inst);
        }

        // Math
        if (t.startsWith("math/") || t.contains("/math/")) {
            int idx = t.indexOf("math/");
            return new MathNode(inst, t.substring(idx + "math/".length()));
        }

        // Logic
        if (t.startsWith("logic/")) {
            return new LogicNode(inst, t.substring("logic/".length()));
        }

        // Conversions
        if (t.startsWith("conv/")) {
            return new ConvNode(inst, t.substring("conv/".length()));
        }

        // Mux / Demux / Selectors
        if (t.startsWith("mux/")) {
            return new MuxNode(inst);
        }
        if (t.startsWith("demux/")) {
            return new DemuxNode(inst);
        }
        if (t.startsWith("sel/")) {
            return new SelNode(inst);
        }

        // Random
        if (t.startsWith("rand/")) {
            return new RandNode(inst, t);
        }

        // Timer
        if (t.startsWith("timer/")) {
            return new TimerNode(inst);
        }

        // Tables
        if (t.startsWith("table/alloc")) {
            return new TableAllocNode(inst);
        }
        if (t.startsWith("table/read")) {
            return new TableReadNode(inst);
        }
        if (t.startsWith("table/write")) {
            return new TableWriteNode(inst);
        }
        if (t.startsWith("table/play")) {
            return new TablePlayNode(inst);
        }
        if (t.startsWith("table/record")) {
            return new TableRecordNode(inst);
        }

        // Wave player
        if (t.startsWith("wave/play")) {
            return new WavePlayNode(inst);
        }

        // String / Util
        if (t.startsWith("string/c")) {
            return new StringConstNode(inst);
        }

        return null;
    }

    private static final class NoOpNode extends HostNode {
        NoOpNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
        }
    }

    // --- Subpatch I/O ---

    private static final class SubpatchInletNode extends HostNode {
        SubpatchInletNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            Signal src = ctx.subpatchInlets.get(instanceName.toLowerCase());
            if (src == null) {
                return;
            }
            float[] dst = outAudio(0);
            System.arraycopy(src.audio, 0, dst, 0, B);
            setOutAkso(0, src.akso);
            // Restore audio buffer (setOutAkso overwrote audio from akso)
            System.arraycopy(src.audio, 0, dst, 0, B);
        }
    }

    private static final class SubpatchOutletNode extends HostNode {
        SubpatchOutletNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            Signal dst = ctx.subpatchOutlets.computeIfAbsent(instanceName.toLowerCase(), k -> new Signal());
            System.arraycopy(inAudio(0), 0, dst.audio, 0, B);
            dst.akso = inAkso(0);
            dst.intVal = inInt(0);
            dst.boolVal = inBool(0);
        }
    }

    private static final class PolyIndexNode extends HostNode {
        PolyIndexNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            setOutInt(0, ctx.polyIndex);
        }
    }

    private static final class CycleCounterNode extends HostNode {
        CycleCounterNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            setOutInt(0, (int) (ctx.sampleCount & 0x7FFFFFFF));
        }
    }

    // --- Displays ---

    private static final class ScopeDisplayNode extends HostNode {
        private final boolean kRate;
        private final int[] ring = new int[128];
        private int writeIdx = 0;

        ScopeDisplayNode(IAxoObjectInstance inst, boolean kRate) {
            super(inst);
            this.kRate = kRate;
        }

        @Override
        public void process(HostPatchContext ctx) {
            if (kRate) {
                float v = inNorm(0);
                ring[writeIdx] = HostDspMath.clampInt(Math.round(v * 63.0f), -64, 63);
                writeIdx = (writeIdx + 1) & 127;
                if (outletCount() > 0) {
                    setOutAkso(0, inAkso(0));
                }
            } else {
                float[] in = inAudio(0);
                for (int i = 0; i < B; i++) {
                    ring[writeIdx] = HostDspMath.clampInt(Math.round(in[i] * 63.0f), -64, 63);
                    writeIdx = (writeIdx + 1) & 127;
                }
                if (outletCount() > 0) {
                    System.arraycopy(in, 0, outAudio(0), 0, B);
                    syncOutAudioToAkso(0);
                }
            }
            if (writeIdx == 0) {
                dispScope = ring.clone();
            }
        }
    }

    private static final class VuDisplayNode extends HostNode {
        private final AtomicInteger peakBits = new AtomicInteger(0);

        VuDisplayNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] in = inAudio(0);
            latchPeak(peakBits, in);
            if (outletCount() > 0) {
                System.arraycopy(in, 0, outAudio(0), 0, B);
                syncOutAudioToAkso(0);
            }
        }

        @Override
        public void updateDisplays() {
            dispFrac = consumePeak(peakBits) * 64.0f;
            super.updateDisplays();
        }
    }

    private static final class FracDisplayNode extends HostNode {
        FracDisplayNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float v = inAkso(0);
            dispFrac = v;
            if (outletCount() > 0) {
                setOutAkso(0, v);
            }
        }
    }

    private static final class IntDisplayNode extends HostNode {
        IntDisplayNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            int v = inInt(0);
            dispInt = v;
            if (outletCount() > 0) {
                setOutInt(0, v);
            }
        }
    }

    private static final class BoolDisplayNode extends HostNode {
        BoolDisplayNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            boolean b = inBool(0);
            dispBool = b;
            if (outletCount() > 0) {
                setOutBool(0, b);
            }
        }
    }

    // --- Controls & Constants ---

    private static final class CtrlFracNode extends HostNode {
        CtrlFracNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            setOutAkso(0, paramAkso(0, 0f));
        }
    }

    private static final class CtrlIntNode extends HostNode {
        CtrlIntNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            setOutInt(0, paramInt(0, 0));
        }
    }

    private static final class CtrlBoolNode extends HostNode {
        CtrlBoolNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            setOutBool(0, paramBool(0, false));
        }
    }

    private static final class AutomationNode extends HostNode {
        AutomationNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            // Reads live value driven by AutomationMicroGraph parameter
            setOutAkso(0, paramAkso("value", paramAkso(0, 0f)));
        }
    }

    private static final class ConstNode extends HostNode {
        ConstNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            setOutInt(0, attrInt("value", 0));
        }
    }

    private static final class StringConstNode extends HostNode {
        StringConstNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            setOutStr(0, attrString("str", ""));
        }
    }

    // --- Math ---

    private static final class MathNode extends HostNode {
        private final String op;
        private float glideState = 0f;

        MathNode(IAxoObjectInstance inst, String op) {
            super(inst);
            this.op = op;
        }

        @Override
        public void process(HostPatchContext ctx) {
            boolean audioMode = isAudioOutlet(0) || op.endsWith("~") || op.contains("tilde") || op.startsWith("*~") || op.startsWith("+~");
            if (op.startsWith("+") || op.startsWith("add")) {
                if (audioMode) {
                    float[] a = inAudio(0), b = inAudio(1), o = outAudio(0);
                    for (int i = 0; i < B; i++) o[i] = a[i] + b[i];
                    syncOutAudioToAkso(0);
                } else {
                    setOutAkso(0, inAkso(0) + inAkso(1) + paramAkso(0, 0f));
                }
            } else if (op.startsWith("-") || op.startsWith("sub")) {
                if (audioMode) {
                    float[] a = inAudio(0), b = inAudio(1), o = outAudio(0);
                    for (int i = 0; i < B; i++) o[i] = a[i] - b[i];
                    syncOutAudioToAkso(0);
                } else {
                    setOutAkso(0, inAkso(0) - inAkso(1));
                }
            } else if (op.startsWith("*c")) {
                float c = paramNorm(0, 0.5f);
                if (audioMode) {
                    float[] a = inAudio(0), o = outAudio(0);
                    for (int i = 0; i < B; i++) o[i] = a[i] * c;
                    syncOutAudioToAkso(0);
                } else {
                    setOutAkso(0, inAkso(0) * c);
                }
            } else if (op.startsWith("*") || op.startsWith("mul")) {
                if (audioMode) {
                    float[] a = inAudio(0), b = inAudio(1), o = outAudio(0);
                    for (int i = 0; i < B; i++) o[i] = a[i] * b[i];
                    syncOutAudioToAkso(0);
                } else {
                    setOutNorm(0, inNorm(0) * inNorm(1));
                }
            } else if (op.startsWith("gain")) {
                float g = paramNorm(0, 0.5f) * 2.0f;
                if (audioMode) {
                    float[] a = inAudio(0), o = outAudio(0);
                    for (int i = 0; i < B; i++) o[i] = a[i] * g;
                    syncOutAudioToAkso(0);
                } else {
                    setOutAkso(0, inAkso(0) * g);
                }
            } else if (op.startsWith("inv")) {
                if (audioMode) {
                    float[] a = inAudio(0), o = outAudio(0);
                    for (int i = 0; i < B; i++) o[i] = -a[i];
                    syncOutAudioToAkso(0);
                } else {
                    setOutAkso(0, -inAkso(0));
                }
            } else if (op.startsWith("abs")) {
                if (audioMode) {
                    float[] a = inAudio(0), o = outAudio(0);
                    for (int i = 0; i < B; i++) o[i] = Math.abs(a[i]);
                    syncOutAudioToAkso(0);
                } else {
                    setOutAkso(0, Math.abs(inAkso(0)));
                }
            } else if (op.startsWith("min")) {
                if (audioMode) {
                    float[] a = inAudio(0), b = inAudio(1), o = outAudio(0);
                    for (int i = 0; i < B; i++) o[i] = Math.min(a[i], b[i]);
                    syncOutAudioToAkso(0);
                } else {
                    setOutAkso(0, Math.min(inAkso(0), inAkso(1)));
                }
            } else if (op.startsWith("max")) {
                if (audioMode) {
                    float[] a = inAudio(0), b = inAudio(1), o = outAudio(0);
                    for (int i = 0; i < B; i++) o[i] = Math.max(a[i], b[i]);
                    syncOutAudioToAkso(0);
                } else {
                    setOutAkso(0, Math.max(inAkso(0), inAkso(1)));
                }
            } else if (op.startsWith("sin")) {
                setOutNorm(0, (float) Math.sin(inNorm(0) * HostDspMath.TWO_PI));
            } else if (op.startsWith("cos")) {
                setOutNorm(0, (float) Math.cos(inNorm(0) * HostDspMath.TWO_PI));
            } else if (op.startsWith("glide") || op.startsWith("smooth")) {
                float target = inAkso(0);
                float rate = 1.0f - HostDspMath.clamp(paramNorm(0, 0.5f), 0f, 0.995f);
                glideState += (0.005f + rate * 0.25f) * (target - glideState);
                setOutAkso(0, glideState);
            } else if (op.startsWith("map")) {
                // TSG/math/map: maps unipolar input [0..1] to [a..b]
                float a = paramAkso("a", paramAkso(0, 0f));
                float b = paramAkso("b", paramAkso(1, 64f));
                float t = HostDspMath.clamp(inNorm(0), 0f, 1f);
                setOutAkso(0, a + (b - a) * t);
            } else if (op.startsWith(">>")) {
                int shift = HostDspMath.clampInt(attrInt("shift", 1), 0, 16);
                float scale = 1.0f / (float) (1 << shift);
                if (audioMode) {
                    float[] a = inAudio(0), o = outAudio(0);
                    for (int i = 0; i < B; i++) o[i] = a[i] * scale;
                    syncOutAudioToAkso(0);
                } else {
                    setOutAkso(0, inAkso(0) * scale);
                }
            } else if (op.startsWith("<<")) {
                int shift = HostDspMath.clampInt(attrInt("shift", 1), 0, 8);
                float scale = (float) (1 << shift);
                if (audioMode) {
                    float[] a = inAudio(0), o = outAudio(0);
                    for (int i = 0; i < B; i++) o[i] = HostDspMath.softClip(a[i] * scale);
                    syncOutAudioToAkso(0);
                } else {
                    setOutAkso(0, inAkso(0) * scale);
                }
            } else if (op.startsWith("quantize")) {
                int bits = Math.max(1, attrInt("bits", 4));
                float step = 64.0f / (1 << bits);
                setOutAkso(0, Math.round(inAkso(0) / step) * step);
            } else if (op.startsWith("div")) {
                float invDiv = 0f;
                String rest = op.substring(3).trim();
                if (!rest.isEmpty()) {
                    try {
                        float n = Float.parseFloat(rest);
                        if (n > 0f) invDiv = 1.0f / n;
                    } catch (NumberFormatException ignored) {
                    }
                }
                if (invDiv > 0f) {
                    if (audioMode) {
                        float[] a = inAudio(0), o = outAudio(0);
                        for (int i = 0; i < B; i++) o[i] = a[i] * invDiv;
                        syncOutAudioToAkso(0);
                    } else {
                        setOutAkso(0, inAkso(0) * invDiv);
                    }
                } else {
                    float d = inAkso(1);
                    setOutAkso(0, Math.abs(d) > 1e-5f ? (inAkso(0) / d) : 0f);
                }
            } else if (op.startsWith(">")) {
                setOutBool(0, inAkso(0) > inAkso(1));
            } else if (op.startsWith("<")) {
                setOutBool(0, inAkso(0) < inAkso(1));
            } else if (op.startsWith("==")) {
                setOutBool(0, Math.abs(inAkso(0) - inAkso(1)) < 0.01f);
            } else {
                if (audioMode) {
                    System.arraycopy(inAudio(0), 0, outAudio(0), 0, B);
                    syncOutAudioToAkso(0);
                } else {
                    setOutAkso(0, inAkso(0));
                }
            }
        }
    }

    // --- Logic ---

    private static final class LogicNode extends HostNode {
        private final String op;
        private boolean prevIn = false;
        private boolean state = false;
        private int count = 0;

        LogicNode(IAxoObjectInstance inst, String op) {
            super(inst);
            this.op = op;
        }

        @Override
        public void process(HostPatchContext ctx) {
            boolean a = inBool(0);
            boolean b = inBool(1);
            if (op.startsWith("and")) {
                setOutBool(0, a && b);
            } else if (op.startsWith("or")) {
                setOutBool(0, a || b);
            } else if (op.startsWith("xor")) {
                setOutBool(0, a ^ b);
            } else if (op.startsWith("inv") || op.startsWith("not")) {
                setOutBool(0, !a);
            } else if (op.startsWith("flipflop") || op.startsWith("toggle")) {
                if (a && !prevIn) {
                    state = !state;
                }
                if (hasInlet("reset") && inBool("reset")) {
                    state = false;
                }
                prevIn = a;
                setOutBool(0, state);
            } else if (op.startsWith("counter")) {
                if (a && !prevIn) {
                    int max = Math.max(1, paramInt("maximum", paramInt(0, 8)));
                    count = (count + 1) % max;
                    setOutBool(1, count == 0);
                } else if (outletCount() > 1) {
                    setOutBool(1, false);
                }
                if (b) {
                    count = 0;
                }
                prevIn = a;
                setOutInt(0, count);
            } else if (op.startsWith("change")) {
                boolean ch = (a != prevIn);
                prevIn = a;
                setOutBool(0, ch);
            } else {
                setOutBool(0, a);
            }
        }
    }

    // --- Conversions ---

    private static final class ConvNode extends HostNode {
        private final String op;
        private float prevInterp = 0f;

        ConvNode(IAxoObjectInstance inst, String op) {
            super(inst);
            this.op = op;
        }

        @Override
        public void process(HostPatchContext ctx) {
            if (op.contains("unipolar2bipolar")) {
                setOutAkso(0, (inAkso(0) - 32.0f) * 2.0f);
            } else if (op.contains("bipolar2unipolar")) {
                setOutAkso(0, inAkso(0) * 0.5f + 32.0f);
            } else if (op.contains("interp")) {
                float target = inNorm(0);
                float[] o = outAudio(0);
                float step = (target - prevInterp) / B;
                float v = prevInterp;
                for (int i = 0; i < B; i++) {
                    v += step;
                    o[i] = v;
                }
                prevInterp = target;
                syncOutAudioToAkso(0);
            } else if (op.contains("to i")) {
                setOutInt(0, Math.round(inAkso(0)));
            } else if (op.contains("to f")) {
                setOutAkso(0, inInt(0));
            } else if (op.contains("to b")) {
                setOutBool(0, inAkso(0) > 0.01f || inInt(0) != 0);
            } else {
                setOutAkso(0, inAkso(0));
            }
        }
    }

    // --- Mux / Demux / Sel ---

    private static final class MuxNode extends HostNode {
        MuxNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            int nInputs = Math.max(1, inletCount() - 1);
            int sel = HostDspMath.clampInt(inInt(inletCount() - 1), 0, nInputs - 1);
            if (isAudioOutlet(0)) {
                float[] src = inAudio(sel);
                System.arraycopy(src, 0, outAudio(0), 0, B);
                syncOutAudioToAkso(0);
            } else {
                setOutAkso(0, inAkso(sel));
                setOutInt(0, inInt(sel));
            }
        }
    }

    private static final class DemuxNode extends HostNode {
        DemuxNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            int sel = HostDspMath.clampInt(inInt(1), 0, Math.max(0, outletCount() - 1));
            float[] src = inAudio(0);
            for (int o = 0; o < outletCount(); o++) {
                if (isAudioOutlet(o)) {
                    float[] dst = outAudio(o);
                    if (o == sel) {
                        System.arraycopy(src, 0, dst, 0, B);
                    } else {
                        for (int i = 0; i < B; i++) dst[i] = 0f;
                    }
                    syncOutAudioToAkso(o);
                } else {
                    setOutAkso(o, (o == sel) ? inAkso(0) : 0f);
                }
            }
        }
    }

    private static final class SelNode extends HostNode {
        SelNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            int step = Math.max(0, inInt(0));
            int pattern = paramInt(0, 0);
            boolean bit = ((pattern >> (step & 31)) & 1) != 0;
            setOutBool(0, bit);
            if (outletCount() > 1) {
                setOutInt(1, step);
            }
        }
    }

    // --- Random ---

    private static final class RandNode extends HostNode {
        private final boolean trigMode;
        private final Random rng = new Random();
        private boolean prevTrig = false;
        private float val = 0f;

        RandNode(IAxoObjectInstance inst, String t) {
            super(inst);
            this.trigMode = t.contains("trig") || hasInlet("trig");
        }

        @Override
        public void process(HostPatchContext ctx) {
            if (!trigMode || (inBool(0) && !prevTrig)) {
                val = (rng.nextFloat() * 2f - 1f) * 64.0f;
            }
            prevTrig = inBool(0);
            setOutAkso(0, val);
        }
    }

    // --- Timer ---

    private static final class TimerNode extends HostNode {
        private int ticks = 0;
        private boolean active = false;
        private boolean prevTrig = false;

        TimerNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            boolean trig = inBool(0);
            if (trig && !prevTrig) {
                active = true;
                float sec = HostDspMath.envParamToSeconds(paramAkso(0, 0f));
                ticks = Math.max(1, Math.round(sec * HostDspMath.KR));
            }
            prevTrig = trig;
            if (active) {
                ticks--;
                if (ticks <= 0) {
                    active = false;
                    setOutBool(0, true);
                    return;
                }
            }
            setOutBool(0, false);
        }
    }

    // --- Tables ---

    private static final class TableAllocNode extends HostNode {
        TableAllocNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            int size = Math.max(64, attrInt("size", 4096));
            ctx.getOrCreateTable(instanceName, size);
        }

        @Override
        public void process(HostPatchContext ctx) {
        }
    }

    private static final class TableReadNode extends HostNode {
        private HostPatchContext.TableBuffer tb;

        TableReadNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            tb = ctx.findTable(attrString("table", ""));
        }

        @Override
        public void process(HostPatchContext ctx) {
            if (tb == null) {
                tb = ctx.findTable(attrString("table", ""));
                if (tb == null) return;
            }
            int maxIdx = tb.data.length - 1;
            if (isAudioOutlet(0)) {
                float[] ph = inAudio(0);
                float[] out = outAudio(0);
                for (int i = 0; i < B; i++) {
                    float pos = HostDspMath.clamp(ph[i], 0f, 1f) * maxIdx;
                    int i0 = (int) pos;
                    int i1 = Math.min(i0 + 1, maxIdx);
                    float frac = pos - i0;
                    out[i] = tb.data[i0] * (1f - frac) + tb.data[i1] * frac;
                }
                syncOutAudioToAkso(0);
            } else {
                int idx = HostDspMath.clampInt(Math.round(inNorm(0) * maxIdx), 0, maxIdx);
                setOutNorm(0, tb.data[idx]);
            }
        }
    }

    private static final class TableWriteNode extends HostNode {
        private HostPatchContext.TableBuffer tb;

        TableWriteNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            tb = ctx.findTable(attrString("table", ""));
        }

        @Override
        public void process(HostPatchContext ctx) {
            if (tb == null) {
                tb = ctx.findTable(attrString("table", ""));
                if (tb == null) return;
            }
            if (!hasInlet("trig") || inBool("trig")) {
                int idx = HostDspMath.clampInt(inInt(0), 0, tb.data.length - 1);
                tb.data[idx] = inNorm(1);
            }
        }
    }

    private static final class TablePlayNode extends HostNode {
        private HostPatchContext.TableBuffer tb;
        private int pos = -1;
        private boolean prevStart = false;

        TablePlayNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            tb = ctx.findTable(attrString("table", ""));
        }

        @Override
        public void process(HostPatchContext ctx) {
            if (tb == null) {
                tb = ctx.findTable(attrString("table", ""));
                if (tb == null) return;
            }
            boolean start = hasInlet("start") ? inBool("start") : inBool(0);
            boolean stop = hasInlet("stop") && inBool("stop");
            if (start && !prevStart) {
                pos = 0;
            }
            if (stop) {
                pos = -1;
            }
            prevStart = start;
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                if (pos >= 0 && pos < tb.data.length) {
                    out[i] = tb.data[pos++];
                } else {
                    out[i] = 0f;
                    pos = -1;
                }
            }
            syncOutAudioToAkso(0);
        }
    }

    private static final class TableRecordNode extends HostNode {
        private HostPatchContext.TableBuffer tb;
        private int pos = -1;
        private boolean prevStart = false;

        TableRecordNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            tb = ctx.findTable(attrString("table", ""));
        }

        @Override
        public void process(HostPatchContext ctx) {
            if (tb == null) {
                tb = ctx.findTable(attrString("table", ""));
                if (tb == null) return;
            }
            boolean start = hasInlet("start") ? inBool("start") : inBool(1);
            if (start && !prevStart) {
                pos = 0;
            }
            prevStart = start;
            float[] in = inAudio(0);
            for (int i = 0; i < B; i++) {
                if (pos >= 0 && pos < tb.data.length) {
                    tb.data[pos++] = in[i];
                } else {
                    pos = -1;
                }
            }
        }
    }

    // --- Wave player (loads local WAV file from patch directory if available) ---

    private static final class WavePlayNode extends HostNode {
        private float[] samples = new float[0];
        private int pos = -1;
        private boolean prevTrig = false;

        WavePlayNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            String fn = attrString("fn", "");
            if (fn == null || fn.isEmpty()) {
                return;
            }
            File f = new File(fn);
            if (!f.exists() && ctx.patchDirectory != null) {
                f = new File(ctx.patchDirectory, fn);
            }
            if (!f.exists()) {
                return;
            }
            try (AudioInputStream ais = AudioSystem.getAudioInputStream(f)) {
                AudioFormat target = new AudioFormat(48000, 16, 1, true, false);
                try (AudioInputStream conv = AudioSystem.getAudioInputStream(target, ais)) {
                    byte[] raw = new byte[(int) Math.min(48000 * 2 * 30, conv.available() > 0 ? conv.available() : 48000 * 2 * 4)];
                    int read = conv.read(raw);
                    if (read > 1) {
                        samples = new float[read / 2];
                        for (int i = 0; i < samples.length; i++) {
                            short s = (short) ((raw[i * 2] & 0xFF) | (raw[i * 2 + 1] << 8));
                            samples[i] = s / 32768.0f;
                        }
                    }
                }
            } catch (Throwable ignored) {
            }
        }

        @Override
        public void process(HostPatchContext ctx) {
            boolean trig = inBool(0);
            if (trig && !prevTrig && samples.length > 0) {
                pos = 0;
            }
            prevTrig = trig;
            float[] out = outAudio(0);
            for (int i = 0; i < B; i++) {
                if (pos >= 0 && pos < samples.length) {
                    out[i] = samples[pos++];
                } else {
                    out[i] = 0f;
                    pos = -1;
                }
            }
            syncOutAudioToAkso(0);
        }
    }
}
