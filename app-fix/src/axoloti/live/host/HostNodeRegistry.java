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

        HostNode n = dispatch(inst, t);
        if (n != null) {
            return n;
        }

        // Community objects use "<author>/<category>/..." prefixes (e.g. sss/osc/..., tsg/filter/..., phi/lfo/...).
        // Strip the author prefix and normalize common community category aliases so they route to real DSP nodes.
        int slash = t.indexOf('/');
        if (slash > 0 && slash < t.length() - 1) {
            String stripped = normalizeCommunityAlias(t.substring(slash + 1));
            n = dispatch(inst, stripped);
            if (n != null) {
                return n;
            }
            // Handle 2-level community prefixes like "author/sub/filter/..."
            int slash2 = stripped.indexOf('/');
            if (slash2 > 0 && slash2 < stripped.length() - 1) {
                String stripped2 = normalizeCommunityAlias(stripped.substring(slash2 + 1));
                n = dispatch(inst, stripped2);
                if (n != null) {
                    return n;
                }
            }
        }

        if (!rawType.isEmpty() && WARNED_TYPES.add(rawType)) {
            LOG.log(Level.INFO, "[HostLive] Unmapped node type (using passthrough): {0}", rawType);
        }
        return new PassthroughNode(inst);
    }

    private static HostNode dispatch(IAxoObjectInstance inst, String t) {
        HostNode n;
        if ((n = AudioMidiNodes.create(inst, t)) != null) return n;
        if ((n = OscNodes.create(inst, t)) != null) return n;
        if ((n = FilterNodes.create(inst, t)) != null) return n;
        if ((n = EnvLfoNodes.create(inst, t)) != null) return n;
        if ((n = MixDynDistNodes.create(inst, t)) != null) return n;
        if ((n = FxNodes.create(inst, t)) != null) return n;
        if ((n = UtilityDisplayNodes.create(inst, t)) != null) return n;
        return null;
    }

    private static String normalizeCommunityAlias(String s) {
        if (s.startsWith("filt/")) return "filter/" + s.substring(5);
        if (s.startsWith("control/")) return "ctrl/" + s.substring(8);
        if (s.startsWith("ctrl2/")) return "ctrl/" + s.substring(6);
        if (s.startsWith("vca/")) return "gain/" + s.substring(4);
        if (s.startsWith("switch/")) return "mux/" + s.substring(7);
        if (s.startsWith("pan/")) return "spat/" + s.substring(4);
        return s;
    }

    private static final class PassthroughNode extends HostNode {
        PassthroughNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            int n = Math.min(inletCount(), outletCount());
            for (int i = 0; i < n; i++) {
                if (isAudioOutlet(i)) {
                    float[] in = inAudio(i);
                    float[] out = outAudio(i);
                    System.arraycopy(in, 0, out, 0, B);
                    syncOutAudioToAkso(i);
                } else {
                    setOutAkso(i, inAkso(i));
                }
            }
        }
    }
}
