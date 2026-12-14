package axoloti.live.host;

import java.io.File;
import java.util.HashMap;
import java.util.Map;

/**
 * Shared runtime state for one executing patch (or subpatch voice) in Host Live mode.
 */
public final class HostPatchContext {

    public static final int B = HostDeviceManager.BUFSIZE;

    public final float[] inL = new float[B];
    public final float[] inR = new float[B];
    public final float[] outL = new float[B];
    public final float[] outR = new float[B];

    public final HostMidiIO midiIO;
    public final File patchDirectory;
    public final int midiChannel; // 1..16 (0 = omni)
    public final int polyIndex;
    public final int polyCount;

    // Shared named delay buffers (delay/write* <-> delay/read*)
    public static final class DelayBuffer {
        public final float[] data;
        public final int mask;
        public int writePos;

        public DelayBuffer(int powerOfTwoSize) {
            int sz = 1;
            while (sz < powerOfTwoSize) {
                sz <<= 1;
            }
            this.data = new float[sz];
            this.mask = sz - 1;
        }

        public void write(float sample) {
            writePos = (writePos + 1) & mask;
            data[writePos] = sample;
        }

        public float readInterp(float delaySamples) {
            float d = HostDspMath.clamp(delaySamples, 1.0f, mask - 1);
            int dInt = (int) d;
            float frac = d - dInt;
            int idx0 = (writePos - dInt) & mask;
            int idx1 = (writePos - dInt - 1) & mask;
            return data[idx0] * (1.0f - frac) + data[idx1] * frac;
        }
    }

    // Shared named tables (table/alloc* <-> table/read, write, play, record)
    public static final class TableBuffer {
        public final float[] data;

        public TableBuffer(int size) {
            this.data = new float[Math.max(16, size)];
        }
    }

    private final Map<String, DelayBuffer> delayBuffers = new HashMap<>();
    private final Map<String, TableBuffer> tableBuffers = new HashMap<>();

    // Subpatch I/O bridges (used when this context runs inside a subpatch)
    public final Map<String, HostNode.Signal> subpatchInlets = new HashMap<>();
    public final Map<String, HostNode.Signal> subpatchOutlets = new HashMap<>();

    // Global sample clock (incremented by BUFSIZE each k-rate tick)
    public long sampleCount = 0;

    public HostPatchContext(HostMidiIO midiIO, File patchDirectory, int midiChannel, int polyIndex, int polyCount) {
        this.midiIO = midiIO;
        this.patchDirectory = patchDirectory;
        this.midiChannel = midiChannel;
        this.polyIndex = polyIndex;
        this.polyCount = polyCount;
    }

    public DelayBuffer getOrCreateDelay(String name, int size) {
        String key = (name != null) ? name : "";
        DelayBuffer db = delayBuffers.get(key);
        if (db == null) {
            db = new DelayBuffer(size);
            delayBuffers.put(key, db);
        }
        return db;
    }

    public DelayBuffer findDelay(String name) {
        if (name == null) {
            return null;
        }
        DelayBuffer db = delayBuffers.get(name);
        if (db == null && !delayBuffers.isEmpty()) {
            // Fallback to first delay buffer if objref omitted
            return delayBuffers.values().iterator().next();
        }
        return db;
    }

    public TableBuffer getOrCreateTable(String name, int size) {
        String key = (name != null) ? name : "";
        TableBuffer tb = tableBuffers.get(key);
        if (tb == null) {
            tb = new TableBuffer(size);
            tableBuffers.put(key, tb);
        }
        return tb;
    }

    public TableBuffer findTable(String name) {
        if (name == null) {
            return null;
        }
        TableBuffer tb = tableBuffers.get(name);
        if (tb == null && !tableBuffers.isEmpty()) {
            return tableBuffers.values().iterator().next();
        }
        return tb;
    }

    public void addOutput(float[] l, float[] r) {
        for (int i = 0; i < B; i++) {
            outL[i] += l[i];
            outR[i] += r[i];
        }
    }

    public void addOutputLeft(float[] l) {
        for (int i = 0; i < B; i++) {
            outL[i] += l[i];
        }
    }

    public void addOutputRight(float[] r) {
        for (int i = 0; i < B; i++) {
            outR[i] += r[i];
        }
    }
}
