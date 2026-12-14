package axoloti.patch;

import axoloti.datatypes.DataType;
import axoloti.datatypes.DataTypeBuffer;
import axoloti.live.host.HostLiveSession;
import axoloti.object.IAxoObject;
import axoloti.patch.net.Net;
import axoloti.patch.object.AxoObjectInstanceAbstract;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.inlet.InletInstance;
import axoloti.patch.object.iolet.IoletInstance;
import axoloti.patch.object.outlet.OutletInstance;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Akso Patcher Reborn — Enhanced PatchController.
 *
 * When replacing a node with another node (including live in Host Live mode),
 * preserves audio (Frac32buffer) input and output cable connections even when
 * the new node uses different port names (e.g. in/out <-> inL/inR/outL/outR,
 * wave <-> out, a/o <-> in/out, mono <-> stereo).
 */
public class RebornPatchController extends PatchController {

    protected RebornPatchController(PatchModel model) {
        super(model);
    }

    private static final class InletConn {
        final InletInstance oldInlet;
        final OutletInstance source;

        InletConn(InletInstance oldInlet, OutletInstance source) {
            this.oldInlet = oldInlet;
            this.source = source;
        }
    }

    private static final class OutletConn {
        final OutletInstance oldOutlet;
        final List<InletInstance> destinations;

        OutletConn(OutletInstance oldOutlet, List<InletInstance> destinations) {
            this.oldOutlet = oldOutlet;
            this.destinations = destinations;
        }
    }

    @Override
    public AxoObjectInstanceAbstract changeObjectInstanceType(IAxoObjectInstance o, IAxoObject newtype) {
        if (o == null || newtype == null) {
            return super.changeObjectInstanceType(o, newtype);
        }

        // 1. Snapshot connected audio inlets and outlets BEFORE super disconnects & removes `o`.
        List<InletConn> oldAudioIns = new ArrayList<>();
        int totalOldAudioIns = 0;
        List<InletInstance> oInlets = o.getInletInstances();
        if (oInlets != null) {
            for (InletInstance ii : oInlets) {
                if (isAudio(ii)) {
                    totalOldAudioIns++;
                    Net n = getNetFromIolet(ii);
                    if (n != null && n.getSources() != null && !n.getSources().isEmpty()) {
                        oldAudioIns.add(new InletConn(ii, n.getSources().get(0)));
                    }
                }
            }
        }

        List<OutletConn> oldAudioOuts = new ArrayList<>();
        List<OutletInstance> oOutlets = o.getOutletInstances();
        if (oOutlets != null) {
            for (OutletInstance oi : oOutlets) {
                if (isAudio(oi)) {
                    Net n = getNetFromIolet(oi);
                    if (n != null && n.getDestinations() != null && !n.getDestinations().isEmpty()) {
                        oldAudioOuts.add(new OutletConn(oi, new ArrayList<>(n.getDestinations())));
                    }
                }
            }
        }

        // 2. Standard replacement (creates o2, copies values, reconnects exact-name iolets,
        //    disconnects o, removes o).
        AxoObjectInstanceAbstract o2 = super.changeObjectInstanceType(o, newtype);
        if (o2 == null) {
            return null;
        }

        // 3. Reconnect any audio inlets/outlets that were not matched by exact name.
        try {
            Map<InletInstance, InletInstance> oldInToNewIn = reconnectAudioInlets(o, o2, oldAudioIns, totalOldAudioIns);
            reconnectAudioOutlets(o, o2, oldAudioOuts, oldInToNewIn);
        } catch (Throwable ignored) {
            // Never abort object replacement / EDT event handling if fallback wiring hits an edge case.
        }

        // 4. Immediately hot-swap the Host Live DSP graph if active on this patch.
        HostLiveSession.notifyTopologyChanged(getModel());

        return o2;
    }

    private Map<InletInstance, InletInstance> reconnectAudioInlets(
            IAxoObjectInstance oldObj,
            AxoObjectInstanceAbstract newObj,
            List<InletConn> oldAudioIns,
            int totalOldAudioIns) {

        Map<InletInstance, InletInstance> mapping = new IdentityHashMap<>();
        if (oldAudioIns.isEmpty()) {
            return mapping;
        }

        List<InletInstance> newAudioIns = collectAudioInlets(newObj);
        if (newAudioIns.isEmpty()) {
            return mapping;
        }

        // Identify exact-name audio matches that super.changeObjectInstanceType already connected.
        List<InletConn> unmatchedOld = new ArrayList<>();
        for (InletConn conn : oldAudioIns) {
            InletInstance alreadyMatched = findConnectedByName(newAudioIns, conn.oldInlet.getName());
            if (alreadyMatched != null) {
                mapping.put(conn.oldInlet, alreadyMatched);
            } else {
                unmatchedOld.add(conn);
            }
        }

        List<InletInstance> freeNew = new ArrayList<>();
        for (InletInstance ii2 : newAudioIns) {
            if (getNetFromIolet(ii2) == null) {
                freeNew.add(ii2);
            }
        }

        if (unmatchedOld.isEmpty() || freeNew.isEmpty()) {
            return mapping;
        }

        // Positional 1-to-1 matching for unmatched audio inlets
        int count = Math.min(unmatchedOld.size(), freeNew.size());
        for (int i = 0; i < count; i++) {
            InletConn conn = unmatchedOld.get(i);
            InletInstance target = freeNew.get(i);
            mapping.put(conn.oldInlet, target);
            if (isValidExternalSource(conn.source, oldObj) && getNetFromIolet(target) == null) {
                addConnection(target, conn.source);
            }
        }

        // Mono -> Stereo fan-out: if old node had a single audio input and new node has a stereo pair
        if (totalOldAudioIns == 1
                && unmatchedOld.size() == 1
                && freeNew.size() == 2
                && isStereoPair(freeNew.get(0).getName(), freeNew.get(1).getName())) {
            InletConn mono = unmatchedOld.get(0);
            if (isValidExternalSource(mono.source, oldObj) && getNetFromIolet(freeNew.get(1)) == null) {
                addConnection(freeNew.get(1), mono.source);
            }
        }

        return mapping;
    }

    private boolean isValidExternalSource(OutletInstance src, IAxoObjectInstance oldObj) {
        return src != null
                && src.getParent() != null
                && src.getParent() != oldObj
                && src.getParent().getParent() == getModel();
    }

    private void reconnectAudioOutlets(
            IAxoObjectInstance oldObj,
            AxoObjectInstanceAbstract newObj,
            List<OutletConn> oldAudioOuts,
            Map<InletInstance, InletInstance> oldInToNewIn) {

        if (oldAudioOuts.isEmpty()) {
            return;
        }

        List<OutletInstance> newAudioOuts = collectAudioOutlets(newObj);
        if (newAudioOuts.isEmpty()) {
            return;
        }

        // Identify exact-name audio matches that super.changeObjectInstanceType already connected.
        List<OutletConn> unmatchedOld = new ArrayList<>();
        for (OutletConn conn : oldAudioOuts) {
            OutletInstance alreadyMatched = findConnectedByName(newAudioOuts, conn.oldOutlet.getName());
            if (alreadyMatched == null) {
                unmatchedOld.add(conn);
            }
        }

        List<OutletInstance> freeNew = new ArrayList<>();
        for (OutletInstance oi2 : newAudioOuts) {
            if (getNetFromIolet(oi2) == null) {
                freeNew.add(oi2);
            }
        }

        if (unmatchedOld.isEmpty()) {
            return;
        }

        // Mono -> Stereo split: 1 mono outlet feeding 2 inlets on the same stereo destination object
        if (unmatchedOld.size() == 1 && freeNew.size() >= 2) {
            List<InletInstance> dests = resolveDestinations(oldObj, unmatchedOld.get(0).destinations, oldInToNewIn);
            if (dests.size() == 2
                    && dests.get(0).getParent() != null
                    && dests.get(0).getParent() == dests.get(1).getParent()
                    && isStereoPair(freeNew.get(0).getName(), freeNew.get(1).getName())) {
                InletInstance leftDst = dests.get(0);
                InletInstance rightDst = dests.get(1);
                if (isRightName(leftDst.getName()) && isLeftName(rightDst.getName())) {
                    InletInstance tmp = leftDst;
                    leftDst = rightDst;
                    rightDst = tmp;
                }
                addConnection(leftDst, freeNew.get(0));
                addConnection(rightDst, freeNew.get(1));
                return;
            }
        }

        // Positional 1-to-1 matching for unmatched audio outlets
        int count = Math.min(unmatchedOld.size(), freeNew.size());
        for (int i = 0; i < count; i++) {
            OutletInstance targetOut = freeNew.get(i);
            List<InletInstance> dests = resolveDestinations(oldObj, unmatchedOld.get(i).destinations, oldInToNewIn);
            for (InletInstance dst : dests) {
                connectIfNeeded(dst, targetOut);
            }
        }

        // Stereo -> Mono fallback: if new node has only 1 audio outlet, fan out remaining old
        // audio outlets' destinations (e.g. audio/out stereo right) to that single mono outlet.
        if (unmatchedOld.size() > count && newAudioOuts.size() == 1) {
            OutletInstance monoOut = newAudioOuts.get(0);
            for (int i = count; i < unmatchedOld.size(); i++) {
                List<InletInstance> dests = resolveDestinations(oldObj, unmatchedOld.get(i).destinations, oldInToNewIn);
                for (InletInstance dst : dests) {
                    connectIfNeeded(dst, monoOut);
                }
            }
        }
    }

    private void connectIfNeeded(InletInstance dst, OutletInstance src) {
        Net dstNet = getNetFromIolet(dst);
        Net srcNet = getNetFromIolet(src);
        if (dstNet != null && dstNet == srcNet) {
            return;
        }
        addConnection(dst, src);
    }

    private List<InletInstance> resolveDestinations(
            IAxoObjectInstance oldObj,
            List<InletInstance> rawDests,
            Map<InletInstance, InletInstance> oldInToNewIn) {
        List<InletInstance> resolved = new ArrayList<>(rawDests.size());
        for (InletInstance dst : rawDests) {
            if (dst == null) {
                continue;
            }
            if (dst.getParent() == oldObj) {
                InletInstance remapped = oldInToNewIn.get(dst);
                if (remapped != null) {
                    resolved.add(remapped);
                }
            } else if (dst.getParent() != null && dst.getParent().getParent() == getModel()) {
                resolved.add(dst);
            }
        }
        return resolved;
    }

    private <T extends IoletInstance<?>> T findConnectedByName(List<T> iolets, String name) {
        if (name == null) {
            return null;
        }
        for (T io : iolets) {
            if (name.equals(io.getName()) && getNetFromIolet(io) != null) {
                return io;
            }
        }
        return null;
    }

    private static List<InletInstance> collectAudioInlets(IAxoObjectInstance obj) {
        List<InletInstance> res = new ArrayList<>();
        List<InletInstance> ins = obj.getInletInstances();
        if (ins != null) {
            for (InletInstance ii : ins) {
                if (isAudio(ii)) {
                    res.add(ii);
                }
            }
        }
        return res;
    }

    private static List<OutletInstance> collectAudioOutlets(IAxoObjectInstance obj) {
        List<OutletInstance> res = new ArrayList<>();
        List<OutletInstance> outs = obj.getOutletInstances();
        if (outs != null) {
            for (OutletInstance oi : outs) {
                if (isAudio(oi)) {
                    res.add(oi);
                }
            }
        }
        return res;
    }

    private static boolean isAudio(IoletInstance<?> io) {
        if (io == null) {
            return false;
        }
        DataType dt = io.getDataType();
        return dt instanceof DataTypeBuffer;
    }

    private static boolean isStereoPair(String a, String b) {
        if (a == null || b == null) {
            return false;
        }
        if (isLeftName(a) && isRightName(b)) {
            return true;
        }
        String la = a.toLowerCase(Locale.ROOT);
        String lb = b.toLowerCase(Locale.ROOT);
        return (la.equals("in1") && lb.equals("in2"))
                || (la.equals("out1") && lb.equals("out2"))
                || (la.equals("i1") && lb.equals("i2"))
                || (la.equals("o1") && lb.equals("o2"));
    }

    private static boolean isLeftName(String name) {
        if (name == null) {
            return false;
        }
        String l = name.toLowerCase(Locale.ROOT);
        return l.equals("l") || l.equals("left") || l.endsWith("_l") || l.endsWith("left")
                || name.endsWith("L");
    }

    private static boolean isRightName(String name) {
        if (name == null) {
            return false;
        }
        String l = name.toLowerCase(Locale.ROOT);
        return l.equals("r") || l.equals("right") || l.endsWith("_r") || l.endsWith("right")
                || name.endsWith("R");
    }
}
