package axoloti.live.host;

import axoloti.datatypes.ValueFrac32;
import axoloti.patch.object.AxoObjectInstance;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.attribute.AttributeInstance;
import axoloti.patch.object.display.DisplayInstance;
import axoloti.patch.object.display.DisplayInstanceBool32;
import axoloti.patch.object.display.DisplayInstanceFrac32;
import axoloti.patch.object.display.DisplayInstanceFrac8S128VBar;
import axoloti.patch.object.display.DisplayInstanceFrac8U128VBar;
import axoloti.patch.object.display.DisplayInstanceInt32;
import axoloti.patch.object.inlet.InletInstance;
import axoloti.patch.object.outlet.OutletInstance;
import axoloti.patch.object.parameter.ParameterInstance;
import axoloti.patch.object.parameter.ParameterInstanceBin;
import axoloti.patch.object.parameter.ParameterInstanceFrac32;
import axoloti.patch.object.parameter.ParameterInstanceInt32;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Base class for all Host DSP synthesis/processing nodes.
 * Each node corresponds to one IAxoObjectInstance in a PatchModel.
 */
public abstract class HostNode {

    public static final int B = HostDeviceManager.BUFSIZE;
    private static final float[] SILENCE = new float[B];

    /**
     * Typed signal bus connecting an outlet to one or more inlets.
     */
    public static final class Signal {
        public final float[] audio = new float[B];
        public float akso;     // frac32 in Akso units [-64, +64] (or [0, 64])
        public int intVal;
        public boolean boolVal;
        public String strVal = "";

        public void setNorm(float norm) {
            this.akso = norm * 64.0f;
            this.intVal = Math.round(norm * 64.0f);
            this.boolVal = norm > 0.001f;
        }

        public void setAkso(float aksoVal) {
            this.akso = aksoVal;
            this.intVal = Math.round(aksoVal);
            this.boolVal = aksoVal > 0.01f;
        }

        public void setInt(int v) {
            this.intVal = v;
            this.akso = v;
            this.boolVal = v != 0;
        }

        public void setBool(boolean b) {
            this.boolVal = b;
            this.intVal = b ? 1 : 0;
            this.akso = b ? 64.0f : 0.0f;
        }

        public float norm() {
            return akso / 64.0f;
        }

        public void fillAudioFromAkso() {
            float v = akso / 64.0f;
            for (int i = 0; i < B; i++) {
                audio[i] = v;
            }
        }

        public void updateAksoFromAudio() {
            this.akso = audio[0] * 64.0f;
        }
    }

    protected final IAxoObjectInstance instance;
    protected final String typeName;
    protected final String instanceName;

    private volatile Signal[] inlets = new Signal[0];
    private volatile Signal[] outlets = new Signal[0];
    private volatile boolean[] audioOutlets = new boolean[0];
    private volatile Map<String, Integer> inletIndexByName = new HashMap<>();
    private volatile Map<String, Integer> outletIndexByName = new HashMap<>();

    private volatile ParameterInstance<?, ?>[] params = new ParameterInstance<?, ?>[0];
    private volatile Map<String, ParameterInstance<?, ?>> paramByName = new HashMap<>();
    private volatile Map<String, AttributeInstance<?>> attrByName = new HashMap<>();
    private volatile DisplayInstance<?>[] displays = new DisplayInstance<?>[0];

    // Volatile display state populated on DSP thread, read on Swing EDT
    protected volatile float dispFrac = 0f;
    protected volatile int dispInt = 0;
    protected volatile boolean dispBool = false;
    protected volatile int[] dispScope = null;

    protected HostNode(IAxoObjectInstance instance) {
        this.instance = instance;
        this.typeName = (instance != null && instance.getTypeName() != null)
                ? instance.getTypeName().toLowerCase() : "";
        this.instanceName = (instance != null && instance.getInstanceName() != null)
                ? instance.getInstanceName() : "";
    }

    public final void bind(Signal[] inSignals, Signal[] outSignals) {
        Map<String, Integer> newInMap = new HashMap<>();
        Map<String, Integer> newOutMap = new HashMap<>();
        Map<String, ParameterInstance<?, ?>> newParamMap = new HashMap<>();
        Map<String, AttributeInstance<?>> newAttrMap = new HashMap<>();
        ParameterInstance<?, ?>[] newParams = new ParameterInstance<?, ?>[0];
        DisplayInstance<?>[] newDisplays = new DisplayInstance<?>[0];
        boolean[] newAudioOutlets = new boolean[0];

        if (instance instanceof AxoObjectInstance) {
            AxoObjectInstance aoi = (AxoObjectInstance) instance;
            List<InletInstance> ins = aoi.getInletInstances();
            if (ins != null) {
                for (int i = 0; i < ins.size(); i++) {
                    String n = ins.get(i).getName();
                    if (n != null) {
                        newInMap.put(n.toLowerCase(), i);
                    }
                }
            }
            List<OutletInstance> outs = aoi.getOutletInstances();
            if (outs != null) {
                newAudioOutlets = new boolean[outs.size()];
                for (int i = 0; i < outs.size(); i++) {
                    OutletInstance oi = outs.get(i);
                    String n = oi.getName();
                    if (n != null) {
                        newOutMap.put(n.toLowerCase(), i);
                    }
                    try {
                        if (oi.getDModel() != null
                                && oi.getDModel().getDataType() instanceof axoloti.datatypes.Frac32buffer) {
                            newAudioOutlets[i] = true;
                        }
                    } catch (Throwable ignored) {
                    }
                }
            }
            List<ParameterInstance> plist = aoi.getParameterInstances();
            if (plist != null) {
                newParams = new ParameterInstance<?, ?>[plist.size()];
                for (int i = 0; i < plist.size(); i++) {
                    ParameterInstance<?, ?> p = plist.get(i);
                    newParams[i] = p;
                    if (p.getName() != null) {
                        newParamMap.put(p.getName().toLowerCase(), p);
                    }
                }
            }
            List<AttributeInstance> alist = aoi.getAttributeInstances();
            if (alist != null) {
                for (AttributeInstance<?> a : alist) {
                    if (a.getName() != null) {
                        newAttrMap.put(a.getName().toLowerCase(), a);
                    }
                }
            }
            List<DisplayInstance> dlist = aoi.getDisplayInstances();
            if (dlist != null) {
                newDisplays = dlist.toArray(new DisplayInstance<?>[0]);
            }
        }

        // Atomic publication for lock-free live graph hot-swapping
        this.inletIndexByName = newInMap;
        this.outletIndexByName = newOutMap;
        this.params = newParams;
        this.paramByName = newParamMap;
        this.attrByName = newAttrMap;
        this.displays = newDisplays;
        this.inlets = inSignals;
        this.outlets = outSignals;
        this.audioOutlets = newAudioOutlets;
    }

    public void init(HostPatchContext ctx) {
    }

    public void onMidi(int status, int data1, int data2, HostPatchContext ctx) {
    }

    public abstract void process(HostPatchContext ctx);

    public void dispose() {
    }

    protected final DisplayInstance<?>[] getDisplays() {
        return displays;
    }

    /**
     * Lock-free peak latch called on the DSP thread (3000 Hz) to retain the
     * maximum absolute amplitude across all blocks until the 30 Hz UI tick.
     */
    protected static void latchPeak(AtomicInteger peakBits, float[] buf) {
        float blkPeak = 0f;
        for (int i = 0; i < buf.length; i++) {
            float a = Math.abs(buf[i]);
            if (a > blkPeak && Float.isFinite(a)) {
                blkPeak = a;
            }
        }
        if (blkPeak <= 0f) {
            return;
        }
        int newBits = Float.floatToRawIntBits(blkPeak);
        while (true) {
            int curBits = peakBits.get();
            float cur = Float.intBitsToFloat(curBits);
            if (blkPeak <= cur) {
                return;
            }
            if (peakBits.compareAndSet(curBits, newBits)) {
                return;
            }
        }
    }

    /**
     * Reads and resets the latched peak on the Swing EDT (~30 Hz).
     */
    protected static float consumePeak(AtomicInteger peakBits) {
        return Float.intBitsToFloat(peakBits.getAndSet(0));
    }

    /**
     * Updates stereo VU displays (vuLeft / vuRight) independently on the Swing EDT.
     */
    protected final void updateStereoVuDisplays(AtomicInteger peakLBits, AtomicInteger peakRBits) {
        if (displays.length == 0) {
            return;
        }
        double valL = consumePeak(peakLBits) * 64.0;
        double valR = consumePeak(peakRBits) * 64.0;
        for (int i = 0; i < displays.length; i++) {
            DisplayInstance<?> d = displays[i];
            if (d instanceof DisplayInstanceFrac32) {
                try {
                    String rawName = (d.getDModel() != null) ? d.getDModel().getName() : null;
                    String name = (rawName != null) ? rawName.toLowerCase() : "";
                    boolean isRight = name.contains("right") || (!name.contains("left") && i == 1);
                    d.setValue(isRight ? valR : valL);
                } catch (Throwable ignored) {
                }
            }
        }
    }

    /**
     * Called on Swing EDT (~30 Hz) to update live display widgets (VU, Scope, VBar, etc.).
     */
    public void updateDisplays() {
        if (displays.length == 0) {
            return;
        }
        for (DisplayInstance<?> d : displays) {
            try {
                if (d instanceof DisplayInstanceFrac8S128VBar || d instanceof DisplayInstanceFrac8U128VBar) {
                    int[] sc = dispScope;
                    if (sc != null) {
                        d.setValue(sc);
                    }
                } else if (d instanceof DisplayInstanceFrac32) {
                    d.setValue((double) dispFrac);
                } else if (d instanceof DisplayInstanceBool32) {
                    d.setValue(dispBool ? 1 : 0);
                } else if (d instanceof DisplayInstanceInt32) {
                    d.setValue(dispInt);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * Resets all display widgets to zero on the Swing EDT (e.g. when stopping Live mode).
     */
    public void resetDisplays() {
        if (displays.length == 0) {
            return;
        }
        for (DisplayInstance<?> d : displays) {
            try {
                if (d instanceof DisplayInstanceFrac32) {
                    d.setValue(0.0);
                } else if (d instanceof DisplayInstanceBool32) {
                    d.setValue(0);
                } else if (d instanceof DisplayInstanceInt32) {
                    d.setValue(0);
                }
            } catch (Throwable ignored) {
            }
        }
    }

    // --- Inlet readers ---

    protected final boolean hasInlet(int idx) {
        return idx >= 0 && idx < inlets.length && inlets[idx] != null;
    }

    protected final boolean hasInlet(String name) {
        Integer idx = inletIndexByName.get(name.toLowerCase());
        return idx != null && hasInlet(idx);
    }

    protected final int inletCount() {
        return inlets.length;
    }

    protected final int outletCount() {
        return outlets.length;
    }

    protected final boolean isAudioOutlet(int idx) {
        return idx >= 0 && idx < audioOutlets.length && audioOutlets[idx];
    }

    protected final float[] inAudio(int idx) {
        return hasInlet(idx) ? inlets[idx].audio : SILENCE;
    }

    protected final float[] inAudio(String name) {
        Integer idx = inletIndexByName.get(name.toLowerCase());
        return (idx != null) ? inAudio(idx) : SILENCE;
    }

    protected final float inAkso(int idx) {
        return hasInlet(idx) ? inlets[idx].akso : 0f;
    }

    protected final float inAkso(String name) {
        Integer idx = inletIndexByName.get(name.toLowerCase());
        return (idx != null) ? inAkso(idx) : 0f;
    }

    protected final float inNorm(int idx) {
        return hasInlet(idx) ? inlets[idx].norm() : 0f;
    }

    protected final float inNorm(String name) {
        Integer idx = inletIndexByName.get(name.toLowerCase());
        return (idx != null) ? inNorm(idx) : 0f;
    }

    protected final int inInt(int idx) {
        return hasInlet(idx) ? inlets[idx].intVal : 0;
    }

    protected final int inInt(String name) {
        Integer idx = inletIndexByName.get(name.toLowerCase());
        return (idx != null) ? inInt(idx) : 0;
    }

    protected final boolean inBool(int idx) {
        return hasInlet(idx) && inlets[idx].boolVal;
    }

    protected final boolean inBool(String name) {
        Integer idx = inletIndexByName.get(name.toLowerCase());
        return idx != null && inBool(idx);
    }

    protected final String inStr(int idx) {
        return hasInlet(idx) && inlets[idx].strVal != null ? inlets[idx].strVal : "";
    }

    // --- Outlet writers ---

    protected final float[] outAudio(int idx) {
        if (idx >= 0 && idx < outlets.length && outlets[idx] != null) {
            return outlets[idx].audio;
        }
        return new float[B];
    }

    protected final float[] outAudio(String name) {
        Integer idx = outletIndexByName.get(name.toLowerCase());
        return (idx != null) ? outAudio(idx) : new float[B];
    }

    protected final void setOutAkso(int idx, float akso) {
        if (idx >= 0 && idx < outlets.length && outlets[idx] != null) {
            outlets[idx].setAkso(akso);
            outlets[idx].fillAudioFromAkso();
        }
    }

    protected final void setOutAkso(String name, float akso) {
        Integer idx = outletIndexByName.get(name.toLowerCase());
        if (idx != null) {
            setOutAkso(idx, akso);
        }
    }

    protected final void setOutNorm(int idx, float norm) {
        setOutAkso(idx, norm * 64.0f);
    }

    protected final void setOutNorm(String name, float norm) {
        setOutAkso(name, norm * 64.0f);
    }

    protected final void setOutInt(int idx, int v) {
        if (idx >= 0 && idx < outlets.length && outlets[idx] != null) {
            outlets[idx].setInt(v);
        }
    }

    protected final void setOutInt(String name, int v) {
        Integer idx = outletIndexByName.get(name.toLowerCase());
        if (idx != null) {
            setOutInt(idx, v);
        }
    }

    protected final void setOutBool(int idx, boolean b) {
        if (idx >= 0 && idx < outlets.length && outlets[idx] != null) {
            outlets[idx].setBool(b);
            outlets[idx].fillAudioFromAkso();
        }
    }

    protected final void setOutBool(String name, boolean b) {
        Integer idx = outletIndexByName.get(name.toLowerCase());
        if (idx != null) {
            setOutBool(idx, b);
        }
    }

    protected final void setOutStr(int idx, String s) {
        if (idx >= 0 && idx < outlets.length && outlets[idx] != null) {
            outlets[idx].strVal = (s != null) ? s : "";
        }
    }

    protected final void syncOutAudioToAkso(int idx) {
        if (idx >= 0 && idx < outlets.length && outlets[idx] != null) {
            outlets[idx].updateAksoFromAudio();
        }
    }

    // --- Parameter readers (live, thread-safe reads of current UI values) ---

    protected final int paramCount() {
        return params.length;
    }

    protected final float paramAkso(int idx, float def) {
        if (idx < 0 || idx >= params.length) {
            return def;
        }
        return readParamAkso(params[idx], def);
    }

    protected final float paramAkso(String name, float def) {
        ParameterInstance<?, ?> p = paramByName.get(name.toLowerCase());
        return p != null ? readParamAkso(p, def) : def;
    }

    protected final float paramNorm(int idx, float def) {
        return paramAkso(idx, def * 64.0f) / 64.0f;
    }

    protected final float paramNorm(String name, float def) {
        return paramAkso(name, def * 64.0f) / 64.0f;
    }

    protected final int paramInt(int idx, int def) {
        if (idx < 0 || idx >= params.length) {
            return def;
        }
        return readParamInt(params[idx], def);
    }

    protected final int paramInt(String name, int def) {
        ParameterInstance<?, ?> p = paramByName.get(name.toLowerCase());
        return p != null ? readParamInt(p, def) : def;
    }

    protected final boolean paramBool(int idx, boolean def) {
        if (idx < 0 || idx >= params.length) {
            return def;
        }
        return readParamInt(params[idx], def ? 1 : 0) != 0;
    }

    protected final boolean paramBool(String name, boolean def) {
        ParameterInstance<?, ?> p = paramByName.get(name.toLowerCase());
        return p != null ? (readParamInt(p, def ? 1 : 0) != 0) : def;
    }

    private static float readParamAkso(ParameterInstance<?, ?> p, float def) {
        try {
            Double mod = AutomationModulator.getModulatedAkso(p);
            if (mod != null) {
                return mod.floatValue();
            }
            Object v = p.getValue();
            if (v instanceof ValueFrac32) {
                return (float) ((ValueFrac32) v).getDouble();
            }
            if (v instanceof Number) {
                return ((Number) v).floatValue();
            }
            if (p instanceof ParameterInstanceFrac32) {
                Double dv = ((ParameterInstanceFrac32) p).getValue();
                return dv != null ? dv.floatValue() : def;
            }
        } catch (Throwable ignored) {
        }
        return def;
    }

    private static int readParamInt(ParameterInstance<?, ?> p, int def) {
        try {
            Object v = p.getValue();
            if (v instanceof Number) {
                return ((Number) v).intValue();
            }
            if (v instanceof ValueFrac32) {
                return ((ValueFrac32) v).getInt();
            }
            if (p instanceof ParameterInstanceInt32) {
                return ((ParameterInstanceInt32) p).getValue();
            }
            if (p instanceof ParameterInstanceBin) {
                return ((ParameterInstanceBin) p).getValue();
            }
        } catch (Throwable ignored) {
        }
        return def;
    }

    // --- Attribute readers ---

    protected final String attrString(String name, String def) {
        AttributeInstance<?> a = attrByName.get(name.toLowerCase());
        if (a == null) {
            return def;
        }
        try {
            Object v = a.getValue();
            if (v != null) {
                return v.toString();
            }
            String cv = a.CValue();
            if (cv != null) {
                return cv;
            }
        } catch (Throwable ignored) {
        }
        return def;
    }

    protected final int attrInt(String name, int def) {
        String s = attrString(name, null);
        if (s == null) {
            return def;
        }
        try {
            // Handle strings like "16384 (341ms)" or plain numbers
            String trimmed = s.trim();
            int sp = trimmed.indexOf(' ');
            if (sp > 0) {
                trimmed = trimmed.substring(0, sp);
            }
            return Integer.parseInt(trimmed);
        } catch (NumberFormatException ex) {
            return def;
        }
    }
}
