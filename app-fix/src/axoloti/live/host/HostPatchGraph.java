package axoloti.live.host;

import axoloti.object.AxoObjectFromPatch;
import axoloti.object.IAxoObject;
import axoloti.patch.PatchModel;
import axoloti.patch.net.Net;
import axoloti.patch.object.AxoObjectInstance;
import axoloti.patch.object.AxoObjectInstanceComment;
import axoloti.patch.object.AxoObjectInstanceHyperlink;
import axoloti.patch.object.AxoObjectInstancePatcher;
import axoloti.patch.object.AxoObjectInstanceZombie;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.inlet.InletInstance;
import axoloti.patch.object.outlet.OutletInstance;
import java.io.File;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Compiles a PatchModel into an executable topological graph of HostNodes
 * with typed Signal buses, subpatch embedding, and polyphonic voice allocation.
 */
public final class HostPatchGraph {

    private final PatchModel patchModel;
    private final HostPatchContext context;
    private final List<HostNode> orderedNodes = new ArrayList<>();
    private final Map<IAxoObjectInstance, HostNode> nodeByInstance = new HashMap<>();

    public HostPatchGraph(PatchModel patchModel, HostPatchContext context) {
        this(patchModel, context, null);
    }

    public HostPatchGraph(PatchModel patchModel, HostPatchContext context, HostPatchGraph previous) {
        this.patchModel = patchModel;
        this.context = context;
        build(previous);
    }

    public HostPatchContext getContext() {
        return context;
    }

    public List<HostNode> getNodes() {
        return orderedNodes;
    }

    private void build(HostPatchGraph previous) {
        Map<IAxoObjectInstance, HostNode> reuseMap = (previous != null) ? previous.nodeByInstance : null;
        List<IAxoObjectInstance> rawObjects = patchModel.getObjectInstances();
        List<IAxoObjectInstance> activeObjects = new ArrayList<>();
        for (IAxoObjectInstance obj : rawObjects) {
            if (obj == null
                    || obj instanceof AxoObjectInstanceComment
                    || obj instanceof AxoObjectInstanceHyperlink
                    || obj instanceof AxoObjectInstanceZombie) {
                continue;
            }
            activeObjects.add(obj);
        }

        // 1. Allocate one Signal per outlet of every active object
        Map<OutletInstance, HostNode.Signal> outletSignals = new HashMap<>();
        Map<String, HostNode.Signal> outletSignalsByKey = new HashMap<>();
        Map<String, IAxoObjectInstance> activeObjByName = new HashMap<>();
        Map<IAxoObjectInstance, HostNode.Signal[]> outArrays = new HashMap<>();
        for (IAxoObjectInstance obj : activeObjects) {
            if (obj.getInstanceName() != null) {
                activeObjByName.put(obj.getInstanceName(), obj);
            }
            if (obj instanceof AxoObjectInstance) {
                List<OutletInstance> outs = ((AxoObjectInstance) obj).getOutletInstances();
                HostNode.Signal[] arr = new HostNode.Signal[outs != null ? outs.size() : 0];
                for (int i = 0; i < arr.length; i++) {
                    OutletInstance outInst = outs.get(i);
                    arr[i] = new HostNode.Signal();
                    outletSignals.put(outInst, arr[i]);
                    if (obj.getInstanceName() != null && outInst != null && outInst.getName() != null) {
                        outletSignalsByKey.put(obj.getInstanceName() + "\0" + outInst.getName(), arr[i]);
                    }
                }
                outArrays.put(obj, arr);
            } else {
                outArrays.put(obj, new HostNode.Signal[0]);
            }
        }

        // 2. Wire nets: map each destination InletInstance to its source outlet's Signal
        //    (with (instanceName, ioletName) fallback so stale references after overload
        //    promotion or undo/redo can never produce silent "ghost" connections).
        Map<InletInstance, HostNode.Signal> inletSignals = new HashMap<>();
        Map<String, HostNode.Signal> inletSignalsByKey = new HashMap<>();
        Map<IAxoObjectInstance, Set<IAxoObjectInstance>> dependents = new HashMap<>();
        Map<IAxoObjectInstance, Integer> inDegree = new HashMap<>();
        for (IAxoObjectInstance obj : activeObjects) {
            dependents.put(obj, new HashSet<>());
            inDegree.put(obj, 0);
        }

        List<Net> nets = patchModel.getNets();
        if (nets != null) {
            for (Net net : nets) {
                if (net == null) {
                    continue;
                }
                List<OutletInstance> sources = net.getSources();
                List<InletInstance> dests = net.getDestinations();
                if (sources == null || sources.isEmpty() || dests == null || dests.isEmpty()) {
                    continue;
                }
                OutletInstance srcOutlet = sources.get(0);
                HostNode.Signal sig = outletSignals.get(srcOutlet);
                IAxoObjectInstance srcObj = (srcOutlet != null) ? srcOutlet.getParent() : null;
                if (sig == null && srcObj != null && srcObj.getInstanceName() != null && srcOutlet.getName() != null) {
                    sig = outletSignalsByKey.get(srcObj.getInstanceName() + "\0" + srcOutlet.getName());
                    IAxoObjectInstance resolvedSrc = activeObjByName.get(srcObj.getInstanceName());
                    if (resolvedSrc != null) {
                        srcObj = resolvedSrc;
                    }
                }
                if (sig == null) {
                    continue;
                }
                for (InletInstance dstInlet : dests) {
                    if (dstInlet == null) {
                        continue;
                    }
                    inletSignals.put(dstInlet, sig);
                    IAxoObjectInstance dstObj = dstInlet.getParent();
                    if (dstObj != null && dstObj.getInstanceName() != null && dstInlet.getName() != null) {
                        inletSignalsByKey.put(dstObj.getInstanceName() + "\0" + dstInlet.getName(), sig);
                        IAxoObjectInstance resolvedDst = activeObjByName.get(dstObj.getInstanceName());
                        if (resolvedDst != null) {
                            dstObj = resolvedDst;
                        }
                    }
                    if (srcObj != null && dstObj != null && srcObj != dstObj
                            && dependents.containsKey(srcObj) && inDegree.containsKey(dstObj)) {
                        if (dependents.get(srcObj).add(dstObj)) {
                            inDegree.put(dstObj, inDegree.get(dstObj) + 1);
                        }
                    }
                }
            }
        }

        // 3. Topological sort (Kahn's algorithm; cycles break gracefully by UI order)
        ArrayDeque<IAxoObjectInstance> queue = new ArrayDeque<>();
        for (IAxoObjectInstance obj : activeObjects) {
            if (inDegree.get(obj) == 0) {
                queue.add(obj);
            }
        }
        List<IAxoObjectInstance> sorted = new ArrayList<>(activeObjects.size());
        Set<IAxoObjectInstance> visited = new HashSet<>();
        while (!queue.isEmpty()) {
            IAxoObjectInstance cur = queue.poll();
            if (!visited.add(cur)) {
                continue;
            }
            sorted.add(cur);
            for (IAxoObjectInstance dep : dependents.get(cur)) {
                int d = inDegree.get(dep) - 1;
                inDegree.put(dep, d);
                if (d == 0) {
                    queue.add(dep);
                }
            }
        }
        // Append any cyclic feedback nodes in their natural order (1-block delay like Akso)
        for (IAxoObjectInstance obj : activeObjects) {
            if (!visited.contains(obj)) {
                sorted.add(obj);
            }
        }

        // 4. Instantiate (or reuse!) and bind HostNodes
        List<HostNode> newlyCreated = new ArrayList<>();
        for (IAxoObjectInstance obj : sorted) {
            HostNode node = (reuseMap != null) ? reuseMap.get(obj) : null;
            boolean isNew = (node == null);
            if (isNew) {
                node = createNodeForInstance(obj);
                newlyCreated.add(node);
            }
            HostNode.Signal[] ins;
            if (obj instanceof AxoObjectInstance) {
                List<InletInstance> inList = ((AxoObjectInstance) obj).getInletInstances();
                ins = new HostNode.Signal[inList != null ? inList.size() : 0];
                String objName = obj.getInstanceName();
                for (int i = 0; i < ins.length; i++) {
                    InletInstance inInst = inList.get(i);
                    HostNode.Signal s = inletSignals.get(inInst);
                    if (s == null && objName != null && inInst != null && inInst.getName() != null) {
                        s = inletSignalsByKey.get(objName + "\0" + inInst.getName());
                    }
                    ins[i] = s;
                }
            } else {
                ins = new HostNode.Signal[0];
            }
            node.bind(ins, outArrays.get(obj));
            orderedNodes.add(node);
            nodeByInstance.put(obj, node);
        }

        // 5. Initialize newly created nodes only (delay/table allocators first)
        for (HostNode node : newlyCreated) {
            if (node.typeName.startsWith("delay/write") || node.typeName.startsWith("table/alloc")) {
                node.init(context);
            }
        }
        for (HostNode node : newlyCreated) {
            if (!node.typeName.startsWith("delay/write") && !node.typeName.startsWith("table/alloc")) {
                node.init(context);
            }
        }

        // 6. Dispose nodes that were removed from the patch
        if (reuseMap != null) {
            for (Map.Entry<IAxoObjectInstance, HostNode> e : reuseMap.entrySet()) {
                if (!nodeByInstance.containsKey(e.getKey())) {
                    try {
                        e.getValue().dispose();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }
    }

    private HostNode createNodeForInstance(IAxoObjectInstance obj) {
        // Embedded patcher subpatch
        if (obj instanceof AxoObjectInstancePatcher) {
            PatchModel sub = ((AxoObjectInstancePatcher) obj).getSubPatchModel();
            if (sub != null) {
                return new SubpatchHostNode(obj, sub);
            }
        }
        // External .axs subpatch object (e.g. edrum/bd1, fx/chorus, fx/flanger)
        if (obj instanceof AxoObjectInstance) {
            IAxoObject def = ((AxoObjectInstance) obj).getDModel();
            if (def instanceof AxoObjectFromPatch) {
                PatchModel sub = ((AxoObjectFromPatch) def).getPatchModel();
                if (sub != null) {
                    return new SubpatchHostNode(obj, sub);
                }
            }
        }
        return HostNodeRegistry.create(obj);
    }

    public void dispatchMidi(int status, int data1, int data2) {
        for (int i = 0; i < orderedNodes.size(); i++) {
            orderedNodes.get(i).onMidi(status, data1, data2, context);
        }
    }

    public void processBlock(float[] inL, float[] inR, float[] outL, float[] outR) {
        System.arraycopy(inL, 0, context.inL, 0, HostPatchContext.B);
        System.arraycopy(inR, 0, context.inR, 0, HostPatchContext.B);
        for (int i = 0; i < HostPatchContext.B; i++) {
            context.outL[i] = 0f;
            context.outR[i] = 0f;
        }
        for (int i = 0; i < orderedNodes.size(); i++) {
            orderedNodes.get(i).process(context);
        }
        context.sampleCount += HostPatchContext.B;
        System.arraycopy(context.outL, 0, outL, 0, HostPatchContext.B);
        System.arraycopy(context.outR, 0, outR, 0, HostPatchContext.B);
    }

    public void updateDisplays() {
        for (int i = 0; i < orderedNodes.size(); i++) {
            orderedNodes.get(i).updateDisplays();
        }
    }

    public void resetDisplays() {
        for (int i = 0; i < orderedNodes.size(); i++) {
            orderedNodes.get(i).resetDisplays();
        }
    }

    public void dispose() {
        for (int i = 0; i < orderedNodes.size(); i++) {
            try {
                orderedNodes.get(i).dispose();
            } catch (Throwable ignored) {
            }
        }
    }

    /**
     * Executes an embedded subpatch or .axs object, including polyphonic voice allocation.
     */
    private static final class SubpatchHostNode extends HostNode {

        private final PatchModel subModel;
        private HostPatchGraph[] voices = new HostPatchGraph[0];
        private int[] voiceNotes = new int[0];
        private long[] voiceAge = new long[0];
        private long ageCounter = 0;
        private boolean polyphonic = false;
        private final float[] tmpInL = new float[B];
        private final float[] tmpInR = new float[B];
        private final float[] tmpOutL = new float[B];
        private final float[] tmpOutR = new float[B];
        private final List<axoloti.patch.object.parameter.ParameterInstance> parentParams = new ArrayList<>();
        private final List<axoloti.patch.object.parameter.ParameterInstance> innerParams = new ArrayList<>();

        SubpatchHostNode(IAxoObjectInstance inst, PatchModel subModel) {
            super(inst);
            this.subModel = subModel;
        }

        @Override
        public void init(HostPatchContext parentCtx) {
            // Map parent onParent parameters (e.g. "on", "decay", "amt", or "obj:param")
            // to their matching inner ParameterInstance in subModel so live UI edits propagate!
            parentParams.clear();
            innerParams.clear();
            if (instance instanceof AxoObjectInstance && subModel != null) {
                List<axoloti.patch.object.parameter.ParameterInstance> pList =
                        ((AxoObjectInstance) instance).getParameterInstances();
                List<IAxoObjectInstance> subObjs = subModel.getObjectInstances();
                if (pList != null && subObjs != null) {
                    for (axoloti.patch.object.parameter.ParameterInstance pp : pList) {
                        String pName = pp.getName();
                        if (pName == null) continue;
                        String pLower = pName.toLowerCase();
                        axoloti.patch.object.parameter.ParameterInstance match = null;
                        for (IAxoObjectInstance so : subObjs) {
                            if (!(so instanceof AxoObjectInstance)) continue;
                            String soName = so.getInstanceName() != null ? so.getInstanceName().toLowerCase() : "";
                            List<axoloti.patch.object.parameter.ParameterInstance> ipList =
                                    ((AxoObjectInstance) so).getParameterInstances();
                            if (ipList == null) continue;
                            for (axoloti.patch.object.parameter.ParameterInstance ip : ipList) {
                                String ipName = ip.getName() != null ? ip.getName().toLowerCase() : "";
                                String full = soName + ":" + ipName;
                                if (pLower.equals(full)
                                        || (pLower.equals(soName) && ipList.size() == 1)
                                        || (pLower.equals(soName) && Boolean.TRUE.equals(ip.getOnParent()))) {
                                    match = ip;
                                    break;
                                }
                            }
                            if (match != null) break;
                        }
                        if (match != null) {
                            parentParams.add(pp);
                            innerParams.add(match);
                        }
                    }
                }
            }

            int nVoices = Math.max(1, attrInt("poly", 1));
            polyphonic = nVoices > 1;
            voices = new HostPatchGraph[nVoices];
            voiceNotes = new int[nVoices];
            voiceAge = new long[nVoices];
            File dir = parentCtx.patchDirectory;
            int ch = parentCtx.midiChannel;
            for (int v = 0; v < nVoices; v++) {
                voiceNotes[v] = -1;
                HostPatchContext vCtx = new HostPatchContext(parentCtx.midiIO, dir, ch, v, nVoices);
                voices[v] = new HostPatchGraph(subModel, vCtx);
            }
        }

        @Override
        public void onMidi(int status, int data1, int data2, HostPatchContext parentCtx) {
            if (!polyphonic) {
                if (voices.length > 0) {
                    voices[0].dispatchMidi(status, data1, data2);
                }
                return;
            }
            int cmd = status & 0xF0;
            if (cmd == 0x90 && data2 > 0) {
                // Allocate voice: free voice or oldest voice
                int chosen = -1;
                for (int v = 0; v < voices.length; v++) {
                    if (voiceNotes[v] == data1) {
                        chosen = v;
                        break;
                    }
                }
                if (chosen < 0) {
                    for (int v = 0; v < voices.length; v++) {
                        if (voiceNotes[v] < 0) {
                            chosen = v;
                            break;
                        }
                    }
                }
                if (chosen < 0) {
                    long oldest = Long.MAX_VALUE;
                    chosen = 0;
                    for (int v = 0; v < voices.length; v++) {
                        if (voiceAge[v] < oldest) {
                            oldest = voiceAge[v];
                            chosen = v;
                        }
                    }
                }
                voiceNotes[chosen] = data1;
                voiceAge[chosen] = ++ageCounter;
                voices[chosen].dispatchMidi(status, data1, data2);
            } else if (cmd == 0x80 || (cmd == 0x90 && data2 == 0)) {
                for (int v = 0; v < voices.length; v++) {
                    if (voiceNotes[v] == data1) {
                        voiceNotes[v] = -1;
                        voices[v].dispatchMidi(status, data1, data2);
                    }
                }
            } else {
                // CC, pitch bend, aftertouch broadcast to all voices
                for (HostPatchGraph g : voices) {
                    g.dispatchMidi(status, data1, data2);
                }
            }
        }

        @Override
        public void process(HostPatchContext parentCtx) {
            if (voices.length == 0 || !(instance instanceof AxoObjectInstance)) {
                return;
            }
            AxoObjectInstance aoi = (AxoObjectInstance) instance;
            List<InletInstance> inList = aoi.getInletInstances();
            List<OutletInstance> outList = aoi.getOutletInstances();

            // Sync onParent parameter values from parent UI instance into subpatch model
            for (int p = 0; p < parentParams.size(); p++) {
                try {
                    Object val = parentParams.get(p).getValue();
                    if (val != null) {
                        innerParams.get(p).setValue(val);
                    }
                } catch (Throwable ignored) {
                }
            }

            // Zero parent outlets before summing voices
            for (int o = 0; o < outList.size(); o++) {
                float[] oa = outAudio(o);
                for (int i = 0; i < B; i++) {
                    oa[i] = 0f;
                }
                if (!isAudioOutlet(o)) {
                    setOutAkso(o, 0f);
                }
            }

            float voiceScale = polyphonic ? (float) (1.0 / Math.sqrt(voices.length)) : 1.0f;

            for (int v = 0; v < voices.length; v++) {
                HostPatchContext vCtx = voices[v].getContext();
                // Push parent inlets into subpatch inlets
                for (int i = 0; i < inList.size(); i++) {
                    String name = inList.get(i).getName();
                    if (name == null) {
                        continue;
                    }
                    Signal dst = vCtx.subpatchInlets.computeIfAbsent(name.toLowerCase(), k -> new Signal());
                    float[] srcA = inAudio(i);
                    System.arraycopy(srcA, 0, dst.audio, 0, B);
                    dst.akso = inAkso(i);
                    dst.intVal = inInt(i);
                    dst.boolVal = inBool(i);
                }

                voices[v].processBlock(parentCtx.inL, parentCtx.inR, tmpOutL, tmpOutR);
                // Mix any direct audio/out from subpatch into parent output
                for (int i = 0; i < B; i++) {
                    parentCtx.outL[i] += tmpOutL[i] * voiceScale;
                    parentCtx.outR[i] += tmpOutR[i] * voiceScale;
                }

                // Sum subpatch outlets back to parent outlets (NEVER call setOutBool/setOutAkso on audio outlets!)
                for (int o = 0; o < outList.size(); o++) {
                    String name = outList.get(o).getName();
                    if (name == null) {
                        continue;
                    }
                    Signal src = vCtx.subpatchOutlets.get(name.toLowerCase());
                    if (src != null) {
                        if (isAudioOutlet(o)) {
                            float[] dstA = outAudio(o);
                            for (int i = 0; i < B; i++) {
                                dstA[i] += src.audio[i] * voiceScale;
                            }
                            syncOutAudioToAkso(o);
                        } else if (v == 0) {
                            setOutAkso(o, src.akso);
                            setOutInt(o, src.intVal);
                            setOutBool(o, src.boolVal);
                        }
                    }
                }
            }
        }

        @Override
        public void updateDisplays() {
            if (voices.length > 0) {
                voices[0].updateDisplays();
            }
        }

        @Override
        public void resetDisplays() {
            if (voices.length > 0) {
                voices[0].resetDisplays();
            }
        }

        @Override
        public void dispose() {
            for (HostPatchGraph g : voices) {
                g.dispose();
            }
        }
    }
}
