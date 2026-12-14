package axoloti.live.host;

import axoloti.patch.PatchModel;
import axoloti.patch.net.Net;
import axoloti.patch.object.AxoObjectInstance;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.inlet.InletInstance;
import axoloti.patch.object.outlet.OutletInstance;
import axoloti.patch.object.parameter.ParameterInstance;
import axoloti.patch.object.parameter.preset.Preset;
import axoloti.preferences.Preferences;
import java.io.File;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sound.sampled.LineUnavailableException;
import javax.swing.SwingUtilities;
import javax.swing.Timer;

/**
 * Coordinates a live standalone (no Akso Core) audio/MIDI session on the host computer.
 */
public final class HostLiveSession {

    private static final Logger LOG = Logger.getLogger(HostLiveSession.class.getName());

    private static volatile HostLiveSession activeSession;

    private final PatchModel patchModel;
    private final HostAudioIO audioIO = new HostAudioIO();
    private final HostMidiIO midiIO = new HostMidiIO();
    private volatile HostPatchContext context;
    private volatile HostPatchGraph graph;
    private long lastTopologyHash = 0L;
    private Timer uiTimer;
    private final Runnable prefsListener = this::onPreferencesChanged;

    private HostLiveSession(PatchModel patchModel) {
        this.patchModel = patchModel;
    }

    public static HostLiveSession getActive() {
        return activeSession;
    }

    public static boolean isActive() {
        HostLiveSession s = activeSession;
        return s != null && s.audioIO.isRunning();
    }

    public static boolean isActiveFor(PatchModel model) {
        HostLiveSession s = activeSession;
        return s != null && s.patchModel == model && s.audioIO.isRunning();
    }

    /**
     * Immediately hot-swaps the DSP graph if this patch has an active HostLiveSession
     * (e.g. right after replacing a node and reconnecting its audio cables).
     */
    public static void notifyTopologyChanged(PatchModel model) {
        HostLiveSession s = activeSession;
        if (s == null || model == null || s.patchModel != model || !s.audioIO.isRunning()) {
            return;
        }
        if (SwingUtilities.isEventDispatchThread()) {
            s.checkAndHotSwapTopology();
        } else {
            SwingUtilities.invokeLater(s::checkAndHotSwapTopology);
        }
    }

    public static synchronized HostLiveSession start(PatchModel model) throws LineUnavailableException {
        stopActive();
        HostLiveSession session = new HostLiveSession(model);
        session.startInternal();
        activeSession = session;
        return session;
    }

    public static synchronized void stopActive() {
        HostLiveSession s = activeSession;
        activeSession = null;
        if (s != null) {
            s.stopInternal();
        }
    }

    public static void injectMidiIfActive(int status, int data1, int data2) {
        HostLiveSession s = activeSession;
        if (s != null) {
            s.midiIO.injectMidi(status, data1, data2);
        }
    }

    public PatchModel getPatchModel() {
        return patchModel;
    }

    public void recallPreset(int presetIndex) {
        if (patchModel == null || presetIndex <= 0) {
            return;
        }
        SwingUtilities.invokeLater(() -> {
            List<IAxoObjectInstance> objs = patchModel.getObjectInstances();
            if (objs == null) {
                return;
            }
            for (IAxoObjectInstance obj : objs) {
                if (obj instanceof AxoObjectInstance) {
                    List<ParameterInstance> params = ((AxoObjectInstance) obj).getParameterInstances();
                    if (params != null) {
                        for (ParameterInstance p : params) {
                            Preset pr = p.getPreset(presetIndex);
                            if (pr != null) {
                                p.getController().changeValue(pr.getValue());
                            }
                        }
                    }
                }
            }
        });
    }

    private void startInternal() throws LineUnavailableException {
        File patchDir = null;
        String fn = patchModel.getFileNamePath();
        if (fn != null && !fn.isEmpty() && !"untitled".equals(fn)) {
            File f = new File(fn);
            patchDir = f.getParentFile();
        }
        int midiCh = 1;
        try {
            int ch = patchModel.getMidiChannel();
            if (ch >= 1 && ch <= 16) {
                midiCh = ch;
            }
        } catch (Throwable ignored) {
        }

        this.context = new HostPatchContext(midiIO, patchDir, midiCh, 0, 1);
        this.graph = new HostPatchGraph(patchModel, this.context);
        this.lastTopologyHash = computeTopologyHash(patchModel);

        midiIO.start();
        audioIO.start((inL, inR, outL, outR) -> {
            HostPatchGraph g = this.graph;
            if (g == null) {
                return;
            }
            HostMidiIO.MidiEvent ev;
            while ((ev = midiIO.poll()) != null) {
                g.dispatchMidi(ev.status, ev.data1, ev.data2);
            }
            g.processBlock(inL, inR, outL, outR);
        });

        Preferences.addHostAudioMidiListener(prefsListener);

        SwingUtilities.invokeLater(() -> {
            // Keep patch UNLOCKED in Host Live mode so user can add/delete nodes & cables live!
            patchModel.getController().setLocked(false);
            HostLivePatchBinder.syncLiveSelection(patchModel, true);
            uiTimer = new Timer(33, e -> {
                checkAndHotSwapTopology();
                HostPatchGraph g = this.graph;
                if (g != null) {
                    g.updateDisplays();
                }
                patchModel.getController().setDspLoad(audioIO.getDspLoadPct());
            });
            uiTimer.start();
        });

        LOG.log(Level.INFO, "[HostLive] Patch live on host (unlocked live editing enabled): {0}",
                patchModel.getFileNamePath());
    }

    /**
     * Detects any node addition/deletion or cable connection/disconnection on the EDT
     * and atomically hot-swaps the DSP graph while preserving existing node states.
     */
    private void checkAndHotSwapTopology() {
        long h = computeTopologyHash(patchModel);
        if (h == lastTopologyHash) {
            return;
        }
        lastTopologyHash = h;
        try {
            HostPatchGraph prev = this.graph;
            HostPatchContext ctx = this.context;
            if (ctx == null) {
                return;
            }
            HostPatchGraph next = new HostPatchGraph(patchModel, ctx, prev);
            this.graph = next;
            LOG.log(Level.FINE, "[HostLive] Hot-swapped DSP graph ({0} nodes)", next.getNodes().size());
        } catch (Throwable ex) {
            LOG.log(Level.WARNING, "[HostLive] Hot-swap failed: {0}", ex.getMessage());
        }
    }

    private static long computeTopologyHash(PatchModel pm) {
        long h = 1469598103934665603L;
        List<IAxoObjectInstance> objs = pm.getObjectInstances();
        if (objs != null) {
            h = (h ^ objs.size()) * 1099511628211L;
            for (IAxoObjectInstance o : objs) {
                h = (h ^ System.identityHashCode(o)) * 1099511628211L;
                if (o != null && o.getTypeName() != null) {
                    h = (h ^ o.getTypeName().hashCode()) * 1099511628211L;
                }
            }
        }
        List<Net> nets = pm.getNets();
        if (nets != null) {
            h = (h ^ nets.size()) * 1099511628211L;
            for (Net n : nets) {
                if (n == null) continue;
                List<OutletInstance> srcs = n.getSources();
                if (srcs != null) {
                    h = (h ^ srcs.size()) * 1099511628211L;
                    for (OutletInstance s : srcs) {
                        h = (h ^ System.identityHashCode(s)) * 1099511628211L;
                        if (s != null && s.getName() != null) {
                            h = (h ^ s.getName().hashCode()) * 1099511628211L;
                        }
                    }
                }
                List<InletInstance> dsts = n.getDestinations();
                if (dsts != null) {
                    h = (h ^ dsts.size()) * 1099511628211L;
                    for (InletInstance d : dsts) {
                        h = (h ^ System.identityHashCode(d)) * 1099511628211L;
                        if (d != null && d.getName() != null) {
                            h = (h ^ d.getName().hashCode()) * 1099511628211L;
                        }
                    }
                }
            }
        }
        return h;
    }

    private void onPreferencesChanged() {
        if (!audioIO.isRunning()) {
            return;
        }
        try {
            midiIO.start();
            audioIO.start((inL, inR, outL, outR) -> {
                HostPatchGraph g = this.graph;
                if (g == null) {
                    return;
                }
                HostMidiIO.MidiEvent ev;
                while ((ev = midiIO.poll()) != null) {
                    g.dispatchMidi(ev.status, ev.data1, ev.data2);
                }
                g.processBlock(inL, inR, outL, outR);
            });
            LOG.log(Level.INFO, "[HostLive] Reloaded Host Audio/MIDI devices from Preferences");
        } catch (Throwable ex) {
            LOG.log(Level.WARNING, "[HostLive] Failed to reload Audio/MIDI devices: {0}", ex.getMessage());
        }
    }

    private void stopInternal() {
        Preferences.removeHostAudioMidiListener(prefsListener);
        Timer t = this.uiTimer;
        this.uiTimer = null;
        if (t != null) {
            SwingUtilities.invokeLater(t::stop);
        }
        audioIO.stop();
        midiIO.stop();
        final HostPatchGraph g = this.graph;
        this.graph = null;
        if (g != null) {
            g.dispose();
        }
        SwingUtilities.invokeLater(() -> {
            if (g != null) {
                g.resetDisplays();
            }
            patchModel.getController().setDspLoad(0);
            patchModel.getController().setLocked(false);
            HostLivePatchBinder.syncLiveSelection(patchModel, false);
        });
        LOG.log(Level.INFO, "[HostLive] Stopped");
    }
}
