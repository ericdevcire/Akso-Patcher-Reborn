package axoloti.live.host;

import axoloti.live.host.nodes.AudioMidiNodes;
import axoloti.live.host.nodes.EnvLfoNodes;
import axoloti.live.host.nodes.FilterNodes;
import axoloti.live.host.nodes.FxNodes;
import axoloti.live.host.nodes.MixDynDistNodes;
import axoloti.live.host.nodes.OscNodes;
import axoloti.live.host.nodes.UtilityDisplayNodes;
import axoloti.patch.object.IAxoObjectInstance;
import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Maps every Akso object typeName to its Host DSP synthesis/processing node.
 * Falls back cleanly to a non-crashing passthrough node for unknown community objects.
 */
public final class HostNodeRegistry {

    private static final Logger LOG = Logger.getLogger(HostNodeRegistry.class.getName());
    private static final Set<String> WARNED_TYPES = Collections.newSetFromMap(new ConcurrentHashMap<>());

    private HostNodeRegistry() {
    }

    public static HostNode create(IAxoObjectInstance inst) {
        String rawType = (inst != null && inst.getTypeName() != null) ? inst.getTypeName() : "";
        String t = rawType.toLowerCase();

        HostNode n;
        if ((n = AudioMidiNodes.create(inst, t)) != null) return n;
        if ((n = OscNodes.create(inst, t)) != null) return n;
        if ((n = FilterNodes.create(inst, t)) != null) return n;
        if ((n = EnvLfoNodes.create(inst, t)) != null) return n;
        if ((n = MixDynDistNodes.create(inst, t)) != null) return n;
        if ((n = FxNodes.create(inst, t)) != null) return n;
        if ((n = UtilityDisplayNodes.create(inst, t)) != null) return n;

        if (!rawType.isEmpty() && WARNED_TYPES.add(rawType)) {
            LOG.log(Level.INFO, "[HostLive] Unmapped node type (using passthrough): {0}", rawType);
        }
        return new PassthroughNode(inst);
    }

    private static final class PassthroughNode extends HostNode {
        PassthroughNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            if (inletCount() > 0 && outletCount() > 0) {
                float[] in = inAudio(0);
                float[] out = outAudio(0);
                System.arraycopy(in, 0, out, 0, B);
                setOutAkso(0, inAkso(0));
                System.arraycopy(in, 0, out, 0, B);
            }
        }
    }
}
