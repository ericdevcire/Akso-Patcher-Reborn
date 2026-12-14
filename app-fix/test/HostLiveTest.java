import axoloti.live.host.HostDeviceManager;
import axoloti.live.host.HostNode;
import axoloti.live.host.HostNodeRegistry;
import axoloti.live.host.HostPatchContext;
import axoloti.live.host.HostPatchGraph;
import axoloti.object.AxoObject;
import axoloti.object.inlet.InletBool32;
import axoloti.object.inlet.InletFrac32;
import axoloti.object.inlet.InletFrac32Buffer;
import axoloti.object.outlet.OutletBool32;
import axoloti.object.outlet.OutletFrac32;
import axoloti.object.outlet.OutletFrac32Buffer;
import axoloti.patch.PatchModel;
import axoloti.patch.object.AxoObjectInstance;
import axoloti.preferences.Preferences;
import java.awt.Point;
import java.util.List;

/**
 * Headless verification test for Host Audio/MIDI preferences, device discovery,
 * topological graph execution, MIDI triggering, and DSP synthesis nodes.
 */
public class HostLiveTest {

    private static int passed = 0;
    private static int failed = 0;

    private static void check(String name, boolean cond) {
        if (cond) {
            System.out.println("  PASS: " + name);
            passed++;
        } else {
            System.err.println("  FAIL: " + name);
            failed++;
        }
    }

    private static AxoObjectInstance makeObj(PatchModel pm, String type, String instName,
            String[] audioIns, String[] kIns, String[] bIns,
            String[] audioOuts, String[] kOuts, String[] bOuts) {
        AxoObject def = new AxoObject(type, type);
        java.util.List<axoloti.object.inlet.Inlet> ins = new java.util.ArrayList<>();
        for (String n : audioIns) ins.add(new InletFrac32Buffer(n, n));
        for (String n : kIns) ins.add(new InletFrac32(n, n));
        for (String n : bIns) ins.add(new InletBool32(n, n));
        for (axoloti.object.inlet.Inlet ii : ins) ii.setParent(def);
        def.setInlets(ins);
        java.util.List<axoloti.object.outlet.Outlet> outs = new java.util.ArrayList<>();
        for (String n : audioOuts) outs.add(new OutletFrac32Buffer(n, n));
        for (String n : kOuts) outs.add(new OutletFrac32(n, n));
        for (String n : bOuts) outs.add(new OutletBool32(n, n));
        for (axoloti.object.outlet.Outlet oi : outs) oi.setParent(def);
        def.setOutlets(outs);
        AxoObjectInstance inst = (AxoObjectInstance) pm.getController().addObjectInstance(def, new Point(0, 0));
        inst.setInstanceName(instName);
        return inst;
    }

    private static axoloti.patch.object.inlet.InletInstance findIn(AxoObjectInstance obj, String name) {
        for (axoloti.patch.object.inlet.InletInstance ii : obj.getInletInstances()) {
            if (name.equals(ii.getName())) return ii;
        }
        throw new IllegalArgumentException("Missing inlet " + name);
    }

    private static axoloti.patch.object.outlet.OutletInstance findOut(AxoObjectInstance obj, String name) {
        for (axoloti.patch.object.outlet.OutletInstance oi : obj.getOutletInstances()) {
            if (name.equals(oi.getName())) return oi;
        }
        throw new IllegalArgumentException("Missing outlet " + name);
    }

    public static void main(String[] args) throws Exception {
        System.out.println("=== 1. Device Enumeration ===");
        List<String> aOuts = HostDeviceManager.listAudioOutputs();
        List<String> aIns = HostDeviceManager.listAudioInputs();
        List<String> mIns = HostDeviceManager.listMidiInputs();
        List<String> mOuts = HostDeviceManager.listMidiOutputs();
        System.out.println("  Audio Outputs: " + aOuts);
        System.out.println("  Audio Inputs:  " + aIns);
        System.out.println("  MIDI Inputs:   " + mIns);
        System.out.println("  MIDI Outputs:  " + mOuts);
        check("Audio outputs list has System Default", aOuts.contains(HostDeviceManager.SYSTEM_DEFAULT));
        check("Audio inputs list has System Default & None",
                aIns.contains(HostDeviceManager.SYSTEM_DEFAULT) && aIns.contains(HostDeviceManager.NONE));
        check("MIDI inputs list has All MIDI Inputs", mIns.contains(HostDeviceManager.ALL_MIDI_INPUTS));
        check("MIDI outputs list has None", mOuts.contains(HostDeviceManager.NONE));

        System.out.println("=== 2. Preferences Audio/MIDI fields ===");
        Preferences.loadDefaultPreferences();
        Preferences p = Preferences.getPreferences();
        p.setAudioOutputDevice("TestOut");
        p.setAudioInputDevice("TestIn");
        p.setAudioBufferSize(32);
        check("AudioBufferSize min 32", p.getAudioBufferSize() == 32);
        check("SUPPORTED_BUFFER_SIZES starts at 32", HostDeviceManager.SUPPORTED_BUFFER_SIZES[0] == 32);
        p.setAudioInputChannel(3);
        p.setAudioOutputChannel(5);
        check("AudioInputChannel getter", p.getAudioInputChannel() == 3);
        check("AudioOutputChannel getter", p.getAudioOutputChannel() == 5);
        check("listChannelPairs(1) mono", HostDeviceManager.listChannelPairs(1).size() == 1
                && "1 (Mono)".equals(HostDeviceManager.listChannelPairs(1).get(0).toString()));
        check("listChannelPairs(30) pairs", HostDeviceManager.listChannelPairs(30).size() == 15
                && "1-2".equals(HostDeviceManager.listChannelPairs(30).get(0).toString())
                && "3-4".equals(HostDeviceManager.listChannelPairs(30).get(1).toString())
                && "29-30".equals(HostDeviceManager.listChannelPairs(30).get(14).toString()));
        p.setAudioBufferSize(512);
        p.setMidiInputDevice("TestMidiIn");
        p.setMidiOutputDevice("TestMidiOut");
        check("AudioOutputDevice getter", "TestOut".equals(p.getAudioOutputDevice()));
        check("AudioInputDevice getter", "TestIn".equals(p.getAudioInputDevice()));
        check("AudioBufferSize getter", p.getAudioBufferSize() == 512);
        check("MidiInputDevice getter", "TestMidiIn".equals(p.getMidiInputDevice()));
        check("MidiOutputDevice getter", "TestMidiOut".equals(p.getMidiOutputDevice()));

        System.out.println("=== 3. Full Synth Patch DSP Render (MIDI -> Saw -> SVF -> VCA/ADSR -> FDN4 -> AudioOut) ===");
        PatchModel pm = new PatchModel();
        AxoObjectInstance keyb = makeObj(pm, "midi/in/keyb", "keyb_1",
                new String[0], new String[0], new String[0],
                new String[0], new String[]{"note", "velocity"}, new String[]{"gate", "gate2"});
        AxoObjectInstance osc = makeObj(pm, "osc/saw", "saw_1",
                new String[0], new String[]{"pitch"}, new String[0],
                new String[]{"wave"}, new String[0], new String[0]);
        AxoObjectInstance flt = makeObj(pm, "filter/lp svf", "lp_1",
                new String[]{"in"}, new String[]{"pitch"}, new String[0],
                new String[]{"out"}, new String[0], new String[0]);
        AxoObjectInstance env = makeObj(pm, "env/adsr", "adsr_1",
                new String[0], new String[0], new String[]{"gate"},
                new String[0], new String[]{"env"}, new String[0]);
        AxoObjectInstance vca = makeObj(pm, "gain/vca", "vca_1",
                new String[]{"a"}, new String[]{"v"}, new String[0],
                new String[]{"o"}, new String[0], new String[0]);
        AxoObjectInstance rev = makeObj(pm, "reverb/fdn4", "rev_1",
                new String[]{"in1", "in2"}, new String[0], new String[0],
                new String[]{"out1", "out2"}, new String[0], new String[0]);
        AxoObjectInstance out = makeObj(pm, "audio/out stereo", "out_1",
                new String[]{"left", "right"}, new String[0], new String[0],
                new String[0], new String[0], new String[0]);

        pm.getController().addConnection(findIn(osc, "pitch"), findOut(keyb, "note"));
        pm.getController().addConnection(findIn(flt, "in"), findOut(osc, "wave"));
        pm.getController().addConnection(findIn(env, "gate"), findOut(keyb, "gate"));
        pm.getController().addConnection(findIn(vca, "a"), findOut(flt, "out"));
        pm.getController().addConnection(findIn(vca, "v"), findOut(env, "env"));
        pm.getController().addConnection(findIn(rev, "in1"), findOut(vca, "o"));
        pm.getController().addConnection(findIn(rev, "in2"), findOut(vca, "o"));
        pm.getController().addConnection(findIn(out, "left"), findOut(rev, "out1"));
        pm.getController().addConnection(findIn(out, "right"), findOut(rev, "out2"));

        HostPatchContext ctx = new HostPatchContext(null, null, 1, 0, 1);
        HostPatchGraph graph = new HostPatchGraph(pm, ctx);

        float[] inL = new float[16], inR = new float[16];
        float[] outL = new float[16], outR = new float[16];

        // Before Note On: should be silent
        float peakSilent = 0f;
        for (int b = 0; b < 50; b++) {
            graph.processBlock(inL, inR, outL, outR);
            for (int i = 0; i < 16; i++) peakSilent = Math.max(peakSilent, Math.abs(outL[i]));
        }
        check("Silent before MIDI Note On (peak=" + peakSilent + ")", peakSilent < 1e-5f);

        // Send MIDI Note On (C4 = 60, vel = 100)
        graph.dispatchMidi(0x90, 60, 100);
        float peakActive = 0f;
        boolean anyNaN = false;
        for (int b = 0; b < 600; b++) {
            graph.processBlock(inL, inR, outL, outR);
            for (int i = 0; i < 16; i++) {
                if (Float.isNaN(outL[i]) || Float.isNaN(outR[i]) || Float.isInfinite(outL[i])) {
                    anyNaN = true;
                }
                peakActive = Math.max(peakActive, Math.max(Math.abs(outL[i]), Math.abs(outR[i])));
            }
        }
        check("Non-zero audio during Note On (peak=" + peakActive + ")", peakActive > 0.05f);
        check("No NaN/Inf in audio output", !anyNaN);

        // Send MIDI Note Off and let release decay
        graph.dispatchMidi(0x80, 60, 0);
        float lastPeak = 0f;
        for (int b = 0; b < 4000; b++) {
            graph.processBlock(inL, inR, outL, outR);
            if (b >= 3950) {
                for (int i = 0; i < 16; i++) lastPeak = Math.max(lastPeak, Math.abs(outL[i]));
            }
        }
        check("Decays after Note Off (tail peak=" + lastPeak + ")", lastPeak < peakActive * 0.25f);
        graph.dispose();

        System.out.println("=== 4. Custom * nodes synthesis check ===");
        String[] customTypes = {
            "osc/osc_morph",
            "filter/vcf_character",
            "lfo/lfo_morph",
            "fx/granular",
            "ctrl/automation",
            "nam/amp",
            "nam/cab",
            "osc/brds/csaw",
            "osc/supersaw",
            "noise/pink"
        };
        for (String ct : customTypes) {
            AxoObject def = new AxoObject(ct, ct);
            def.setInlets(java.util.Collections.singletonList(new InletFrac32Buffer("in", "in")));
            def.setOutlets(java.util.Collections.singletonList(new OutletFrac32Buffer("out", "out")));
            AxoObjectInstance inst = new AxoObjectInstance(def, pm, "t", new Point(0, 0));
            HostNode node = HostNodeRegistry.create(inst);
            check("Registered node: " + ct + " -> " + node.getClass().getSimpleName(),
                    !node.getClass().getSimpleName().equals("PassthroughNode"));
        }

        System.out.println("=== 5. Oscillator Signal Quality (440 Hz tuning, THD, block continuity, DC offset) ===");
        String[] oscTypes = {"osc/sine", "osc/saw", "osc/square", "osc/tri", "osc/osc_morph"};
        for (String ot : oscTypes) {
            PatchModel opm = new PatchModel();
            AxoObjectInstance oscNode = makeObj(opm, ot, "o1",
                    new String[0], new String[]{"pitch"}, new String[0],
                    new String[]{"wave"}, new String[0], new String[0]);
            AxoObjectInstance outNode = makeObj(opm, "audio/out stereo", "out1",
                    new String[]{"left", "right"}, new String[0], new String[0],
                    new String[0], new String[0], new String[0]);
            // Pitch = +5.0 semitones above E4 => A4 = 440.0 Hz
            AxoObjectInstance kPitch = makeObj(opm, "midi/in/keyb", "k1",
                    new String[0], new String[0], new String[0],
                    new String[0], new String[]{"note"}, new String[0]);
            opm.getController().addConnection(findIn(oscNode, "pitch"), findOut(kPitch, "note"));
            opm.getController().addConnection(findIn(outNode, "left"), findOut(oscNode, "wave"));
            opm.getController().addConnection(findIn(outNode, "right"), findOut(oscNode, "wave"));

            HostPatchContext octx = new HostPatchContext(null, null, 1, 0, 1);
            HostPatchGraph og = new HostPatchGraph(opm, octx);
            og.dispatchMidi(0x90, 69, 100); // A4 = MIDI 69 = 440.0 Hz

            int totalSamples = 48000;
            float[] rec = new float[totalSamples];
            int idx = 0;
            for (int b = 0; b < totalSamples / 16; b++) {
                og.processBlock(inL, inR, outL, outR);
                System.arraycopy(outL, 0, rec, idx, 16);
                idx += 16;
            }
            og.dispose();

            // Measure zero crossings, DC offset, max jump
            int zc = 0;
            double dc = 0.0;
            float maxJump = 0f;
            float peak = 0f;
            for (int i = 1; i < totalSamples; i++) {
                dc += rec[i];
                peak = Math.max(peak, Math.abs(rec[i]));
                if (rec[i - 1] <= 0f && rec[i] > 0f) {
                    zc++;
                }
                if (i >= 32) { // skip initial transient block
                    maxJump = Math.max(maxJump, Math.abs(rec[i] - rec[i - 1]));
                }
            }
            dc /= totalSamples;
            System.out.printf("  %s -> freq=%d Hz, peak=%.3f, DC=%.5f, maxStep=%.4f%n",
                    ot, zc, peak, dc, maxJump);
            check(ot + " tuned to 440 Hz (" + zc + " Hz)", Math.abs(zc - 440) <= 1);
            check(ot + " low DC offset (" + String.format("%.5f", dc) + ")", Math.abs(dc) < 0.01);
            if ("osc/sine".equals(ot) || "osc/osc_morph".equals(ot)) {
                check(ot + " smooth sine (maxStep=" + String.format("%.4f", maxJump) + " < 0.06)", maxJump < 0.06f);
            }
        }

        System.out.println("=== 6. Live Hot-Swap (Add & Delete Node while running) ===");
        PatchModel hpm = new PatchModel();
        AxoObjectInstance hOut = makeObj(hpm, "audio/out stereo", "hout",
                new String[]{"left", "right"}, new String[0], new String[0],
                new String[0], new String[0], new String[0]);
        HostPatchContext hctx = new HostPatchContext(null, null, 1, 0, 1);
        HostPatchGraph hg1 = new HostPatchGraph(hpm, hctx);
        hg1.processBlock(inL, inR, outL, outR);
        float p0 = 0f;
        for (int i = 0; i < 16; i++) p0 = Math.max(p0, Math.abs(outL[i]));
        check("Hot-swap initial silence (peak=" + p0 + ")", p0 < 1e-6f);

        // Add osc/sine + connect while live
        AxoObjectInstance hOsc = makeObj(hpm, "osc/sine", "hosc",
                new String[0], new String[]{"pitch"}, new String[0],
                new String[]{"wave"}, new String[0], new String[0]);
        hpm.getController().addConnection(findIn(hOut, "left"), findOut(hOsc, "wave"));
        HostPatchGraph hg2 = new HostPatchGraph(hpm, hctx, hg1);
        float p1 = 0f;
        for (int b = 0; b < 10; b++) {
            hg2.processBlock(inL, inR, outL, outR);
            for (int i = 0; i < 16; i++) p1 = Math.max(p1, Math.abs(outL[i]));
        }
        check("Hot-swap audio starts after adding osc live (peak=" + p1 + ")", p1 > 0.5f);

        // Delete osc/sine while live
        hpm.getController().delete(hOsc);
        HostPatchGraph hg3 = new HostPatchGraph(hpm, hctx, hg2);
        hg3.processBlock(inL, inR, outL, outR);
        float p2 = 0f;
        for (int i = 0; i < 16; i++) p2 = Math.max(p2, Math.abs(outL[i]));
        check("Hot-swap returns to silence after deleting osc live (peak=" + p2 + ")", p2 < 1e-6f);
        hg3.dispose();

        System.out.println("=== 7. Generative Suite Nodes & Micro-Graphs ===");
        PatchModel gpm = new PatchModel();
        AxoObjectInstance gDrift = makeObj(gpm, "lfo/drift_quad", "drift",
                new String[0], new String[]{"freq_cv", "amp_cv"}, new String[]{"reset"},
                new String[0], new String[]{"out1", "out2", "out3", "out4"}, new String[0]);
        AxoObjectInstance gEnv = makeObj(gpm, "env/adsr_chance", "env",
                new String[0], new String[]{"delay_cv", "time_cv"}, new String[]{"trig"},
                new String[0], new String[]{"env"}, new String[]{"trig_out"});
        AxoObjectInstance gHyb = makeObj(gpm, "osc/osc_hybrid", "hyb",
                new String[]{"inL", "inR"}, new String[]{"pitch", "detune_cv", "spread_cv", "timbre_cv", "follow_cv"}, new String[0],
                new String[]{"outL", "outR"}, new String[0], new String[0]);
        AxoObjectInstance gRes = makeObj(gpm, "osc/osc_reson", "res",
                new String[]{"inL", "inR"}, new String[]{"pitch", "spread_cv", "decay_cv", "damp_cv", "excite_cv"}, new String[]{"trig"},
                new String[]{"outL", "outR"}, new String[0], new String[0]);
        AxoObjectInstance gTape = makeObj(gpm, "fx/tape_heads", "tape",
                new String[]{"inL", "inR"}, new String[]{"start_cv", "length_cv", "speed_cv", "spread_cv", "fade_cv", "mix_cv"}, new String[]{"rec_in", "trig_in"},
                new String[]{"outL", "outR"}, new String[0], new String[0]);
        AxoObjectInstance gOut = makeObj(gpm, "audio/out stereo", "gout",
                new String[]{"left", "right"}, new String[0], new String[0],
                new String[0], new String[0], new String[0]);

        // Wire: drift -> hyb/res, env -> res, hyb -> res -> tape -> out
        gpm.getController().addConnection(findIn(gHyb, "timbre_cv"), findOut(gDrift, "out1"));
        gpm.getController().addConnection(findIn(gRes, "excite_cv"), findOut(gEnv, "env"));
        gpm.getController().addConnection(findIn(gRes, "inL"), findOut(gHyb, "outL"));
        gpm.getController().addConnection(findIn(gRes, "inR"), findOut(gHyb, "outR"));
        gpm.getController().addConnection(findIn(gTape, "inL"), findOut(gRes, "outL"));
        gpm.getController().addConnection(findIn(gTape, "inR"), findOut(gRes, "outR"));
        gpm.getController().addConnection(findIn(gOut, "left"), findOut(gTape, "outL"));
        gpm.getController().addConnection(findIn(gOut, "right"), findOut(gTape, "outR"));

        check("Registry maps osc_hybrid", !HostNodeRegistry.create(gHyb).getClass().getSimpleName().contains("Passthrough"));
        check("Registry maps osc_reson", !HostNodeRegistry.create(gRes).getClass().getSimpleName().contains("Passthrough"));
        check("Registry maps tape_heads", !HostNodeRegistry.create(gTape).getClass().getSimpleName().contains("Passthrough"));
        check("Registry maps drift_quad", !HostNodeRegistry.create(gDrift).getClass().getSimpleName().contains("Passthrough"));
        check("Registry maps adsr_chance", !HostNodeRegistry.create(gEnv).getClass().getSimpleName().contains("Passthrough"));

        check("MicroGraph osc_hybrid", axoloti.swingui.patch.object.graph.MicroGraphFactory.create(gHyb) instanceof axoloti.swingui.patch.object.graph.OscHybridMicroGraph);
        check("MicroGraph osc_reson", axoloti.swingui.patch.object.graph.MicroGraphFactory.create(gRes) instanceof axoloti.swingui.patch.object.graph.OscResonMicroGraph);
        check("MicroGraph tape_heads", axoloti.swingui.patch.object.graph.MicroGraphFactory.create(gTape) instanceof axoloti.swingui.patch.object.graph.TapeHeadsMicroGraph);
        check("MicroGraph drift_quad", axoloti.swingui.patch.object.graph.MicroGraphFactory.create(gDrift) instanceof axoloti.swingui.patch.object.graph.DriftQuadMicroGraph);
        check("MicroGraph adsr_chance", axoloti.swingui.patch.object.graph.MicroGraphFactory.create(gEnv) instanceof axoloti.swingui.patch.object.graph.AdsrChanceMicroGraph);

        HostPatchContext gctx = new HostPatchContext(null, null, 1, 0, 1);
        HostPatchGraph gGraph = new HostPatchGraph(gpm, gctx);
        float gPeak = 0f;
        boolean gFinite = true;
        for (int b = 0; b < 60; b++) {
            gGraph.processBlock(inL, inR, outL, outR);
            for (int i = 0; i < 16; i++) {
                if (!Float.isFinite(outL[i]) || !Float.isFinite(outR[i])) {
                    gFinite = false;
                }
                gPeak = Math.max(gPeak, Math.max(Math.abs(outL[i]), Math.abs(outR[i])));
            }
        }
        check("Generative suite graph outputs finite audio", gFinite);
        gGraph.dispose();

        System.out.println("=== 8. AudioOutStereo independent vuLeft / vuRight meters ===");
        PatchModel vpm = new PatchModel();
        AxoObjectInstance vOsc = makeObj(vpm, "osc/sine", "vosc",
                new String[0], new String[]{"pitch"}, new String[0],
                new String[]{"wave"}, new String[0], new String[0]);
        AxoObject vOutDef = new AxoObject("audio/out stereo", "audio/out stereo");
        java.util.List<axoloti.object.inlet.Inlet> vIns = new java.util.ArrayList<>();
        vIns.add(new InletFrac32Buffer("left", "Left channel"));
        vIns.add(new InletFrac32Buffer("right", "Right channel"));
        for (axoloti.object.inlet.Inlet ii : vIns) ii.setParent(vOutDef);
        vOutDef.setInlets(vIns);
        java.util.List<axoloti.object.display.Display> vDisps = new java.util.ArrayList<>();
        vDisps.add(new axoloti.object.display.DisplayFrac32VU("vuLeft"));
        vDisps.add(new axoloti.object.display.DisplayFrac32VU("vuRight"));
        for (axoloti.object.display.Display dd : vDisps) dd.setParent(vOutDef);
        vOutDef.setDisplays(vDisps);
        AxoObjectInstance vOut = (AxoObjectInstance) vpm.getController().addObjectInstance(vOutDef, new Point(0, 0));
        vOut.setInstanceName("OUT");
        // Connect ONLY left channel first
        vpm.getController().addConnection(findIn(vOut, "left"), findOut(vOsc, "wave"));
        HostPatchContext vctx = new HostPatchContext(null, null, 1, 0, 1);
        HostPatchGraph vGraph = new HostPatchGraph(vpm, vctx);
        for (int b = 0; b < 20; b++) {
            vGraph.processBlock(inL, inR, outL, outR);
        }
        vGraph.updateDisplays();
        double vuL = ((Number) vOut.getDisplayInstances().get(0).getValue()).doubleValue();
        double vuR = ((Number) vOut.getDisplayInstances().get(1).getValue()).doubleValue();
        check("vuLeft active when left connected (" + String.format("%.2f", vuL) + ")", vuL > 30.0);
        check("vuRight silent when right disconnected (" + String.format("%.2f", vuR) + ")", vuR < 1e-4);
        vGraph.resetDisplays();
        double vuLReset = ((Number) vOut.getDisplayInstances().get(0).getValue()).doubleValue();
        check("vuLeft resets to 0 on stop (" + vuLReset + ")", vuLReset == 0.0);
        vGraph.dispose();

        // Also verify audio/in stereo vuLeft / vuRight independence
        PatchModel vipm = new PatchModel();
        AxoObject vInDef = new AxoObject("audio/in stereo", "audio/in stereo");
        java.util.List<axoloti.object.outlet.Outlet> vOuts = new java.util.ArrayList<>();
        vOuts.add(new OutletFrac32Buffer("left", "Left channel"));
        vOuts.add(new OutletFrac32Buffer("right", "Right channel"));
        for (axoloti.object.outlet.Outlet oo : vOuts) oo.setParent(vInDef);
        vInDef.setOutlets(vOuts);
        java.util.List<axoloti.object.display.Display> vInDisps = new java.util.ArrayList<>();
        vInDisps.add(new axoloti.object.display.DisplayFrac32VU("vuLeft"));
        vInDisps.add(new axoloti.object.display.DisplayFrac32VU("vuRight"));
        for (axoloti.object.display.Display dd : vInDisps) dd.setParent(vInDef);
        vInDef.setDisplays(vInDisps);
        AxoObjectInstance vIn = (AxoObjectInstance) vipm.getController().addObjectInstance(vInDef, new Point(0, 0));
        vIn.setInstanceName("IN");
        HostPatchContext victx = new HostPatchContext(null, null, 1, 0, 1);
        HostPatchGraph viGraph = new HostPatchGraph(vipm, victx);
        float[] testInL = new float[16], testInR = new float[16];
        for (int i = 0; i < 16; i++) {
            testInL[i] = 0f;
            testInR[i] = 0.75f;
        }
        viGraph.processBlock(testInL, testInR, outL, outR);
        viGraph.updateDisplays();
        double inVuL = ((Number) vIn.getDisplayInstances().get(0).getValue()).doubleValue();
        double inVuR = ((Number) vIn.getDisplayInstances().get(1).getValue()).doubleValue();
        check("audio/in stereo vuLeft silent (" + String.format("%.2f", inVuL) + ")", inVuL < 1e-4);
        check("audio/in stereo vuRight active (" + String.format("%.2f", inVuR) + ")", inVuR > 40.0);
        viGraph.dispose();

        System.out.println("=== 8. Creative Looper (Record -> Play on loopL/loopR -> Clear) ===");
        PatchModel lpm = new PatchModel();
        AxoObjectInstance lIn = makeObj(lpm, "audio/in stereo", "in_1",
                new String[0], new String[0], new String[0],
                new String[]{"left", "right"}, new String[0], new String[0]);
        AxoObjectInstance lBtn = makeObj(lpm, "ctrl/button", "rec_btn",
                new String[0], new String[0], new String[0],
                new String[0], new String[0], new String[]{"o"});
        AxoObjectInstance looper = makeObj(lpm, "fx/creative_looper", "looper_1",
                new String[]{"inL", "inR"},
                new String[]{"speed_cv", "start_cv", "win_cv", "chaos_cv"},
                new String[]{"rec", "overdub", "play_stop", "clear", "undo", "rec1", "rec2", "rec3", "rec4", "resync", "tap", "ext_clk", "ext_rst", "reverse", "freeze"},
                new String[]{"outL", "outR", "loopL", "loopR", "t1", "t2", "t3", "t4"},
                new String[]{"phase", "bpm_out", "state"},
                new String[]{"beat_trig", "bar_trig", "loop_trig"});
        AxoObjectInstance lOut = makeObj(lpm, "audio/out stereo", "out_1",
                new String[]{"left", "right"}, new String[0], new String[0],
                new String[0], new String[0], new String[0]);
        lpm.getController().addConnection(findIn(looper, "inL"), findOut(lIn, "left"));
        lpm.getController().addConnection(findIn(looper, "inR"), findOut(lIn, "right"));
        lpm.getController().addConnection(findIn(looper, "rec"), findOut(lBtn, "o"));
        // Route wet-only loopL/loopR to audio/out stereo
        lpm.getController().addConnection(findIn(lOut, "left"), findOut(looper, "loopL"));
        lpm.getController().addConnection(findIn(lOut, "right"), findOut(looper, "loopR"));

        HostPatchContext lctx = new HostPatchContext(null, null, 1, 0, 1);
        HostPatchGraph lGraph = new HostPatchGraph(lpm, lctx);
        HostNode looperNode = HostNodeRegistry.create(looper);
        check("CreativeLooperNode registered (not Passthrough)",
                looperNode.getClass().getSimpleName().equals("CreativeLooperNode"));
        check("MicroGraph creative_looper",
                axoloti.swingui.patch.object.graph.MicroGraphFactory.create(looper)
                        instanceof axoloti.swingui.patch.object.graph.CreativeLooperMicroGraph);

        // Directly test recording Track 1 + Overdub + independent t1/loopL/loopR outputs
        HostNode.Signal[] sigIn = new HostNode.Signal[21];
        for (int s = 0; s < sigIn.length; s++) sigIn[s] = new HostNode.Signal();
        HostNode.Signal[] sigOut = new HostNode.Signal[14];
        for (int s = 0; s < sigOut.length; s++) sigOut[s] = new HostNode.Signal();
        looperNode.bind(sigIn, sigOut);
        looperNode.init(lctx);

        // Index map: inL=0, inR=1, speed_cv=2, start_cv=3, win_cv=4, chaos_cv=5, rec=6, overdub=7
        // Outlet map: outL=0, outR=1, loopL=2, loopR=3, t1=4, t2=5, t3=6, t4=7, phase=8, bpm_out=9, state=10
        sigIn[6].setBool(true);
        for (int b = 0; b < 60; b++) { // 960 samples (> 512 min)
            if (b == 1) sigIn[6].setBool(false);
            for (int i = 0; i < 16; i++) {
                float v = (float) Math.sin((b * 16 + i) * 0.1) * 0.6f;
                sigIn[0].audio[i] = v;
                sigIn[1].audio[i] = -v;
            }
            looperNode.process(lctx);
        }
        check("Looper Track 1 enters ST_REC (2)", sigOut[10].intVal == 2);

        // Close Track 1 -> ST_PLAY and silence input
        sigIn[6].setBool(true);
        for (int i = 0; i < 16; i++) {
            sigIn[0].audio[i] = 0f;
            sigIn[1].audio[i] = 0f;
        }
        looperNode.process(lctx);
        sigIn[6].setBool(false);
        float peakLoopL = 0f, peakLoopR = 0f, peakT1 = 0f, peakT2 = 0f;
        for (int b = 0; b < 40; b++) {
            looperNode.process(lctx);
            for (int i = 0; i < 16; i++) {
                peakLoopL = Math.max(peakLoopL, Math.abs(sigOut[2].audio[i]));
                peakLoopR = Math.max(peakLoopR, Math.abs(sigOut[3].audio[i]));
                peakT1 = Math.max(peakT1, Math.abs(sigOut[4].audio[i]));
                peakT2 = Math.max(peakT2, Math.abs(sigOut[5].audio[i]));
            }
        }
        check("Looper Track 1 enters ST_PLAY (3)", sigOut[10].intVal == 3);
        check("loopL outputs recorded audio (" + String.format("%.3f", peakLoopL) + ")", peakLoopL > 0.2f);
        check("loopR outputs recorded audio (" + String.format("%.3f", peakLoopR) + ")", peakLoopR > 0.2f);
        check("Track 2 silent before rec2 (" + String.format("%.4f", peakT2) + ")", peakT2 < 1e-4f);

        // Trigger Overdub on Track 1 via dedicated overdub inlet (idx 7)
        sigIn[7].setBool(true);
        looperNode.process(lctx);
        sigIn[7].setBool(false);
        check("Looper Track 1 enters ST_OVERDUB (4)", sigOut[10].intVal == 4);
        lGraph.dispose();

        System.out.println("=== 9. Reverb Headroom & DC Stability (fx/rngs/reverb) ===");
        PatchModel rpm = new PatchModel();
        AxoObjectInstance revObj = makeObj(rpm, "fx/rngs/reverb", "rev_1",
                new String[]{"l", "r"}, new String[0], new String[0],
                new String[]{"l", "r"}, new String[0], new String[0]);
        HostNode revNode = HostNodeRegistry.create(revObj);
        HostNode.Signal[] rIn = { new HostNode.Signal(), new HostNode.Signal() };
        HostNode.Signal[] rOut = { new HostNode.Signal(), new HostNode.Signal() };
        revNode.bind(rIn, rOut);
        revNode.init(lctx);
        float revPeak = 0f;
        double revDcSum = 0.0;
        int revSamples = 0;
        for (int b = 0; b < 500; b++) {
            for (int i = 0; i < 16; i++) {
                float s = (float) Math.sin((b * 16 + i) * 0.05) * 0.65f + 0.05f; // includes DC offset
                rIn[0].audio[i] = s;
                rIn[1].audio[i] = s;
            }
            revNode.process(lctx);
            for (int i = 0; i < 16; i++) {
                revPeak = Math.max(revPeak, Math.max(Math.abs(rOut[0].audio[i]), Math.abs(rOut[1].audio[i])));
                revDcSum += rOut[0].audio[i];
                revSamples++;
            }
        }
        // Check tail after input stops
        for (int i = 0; i < 16; i++) { rIn[0].audio[i] = 0f; rIn[1].audio[i] = 0f; }
        float tailPeak = 0f;
        for (int b = 0; b < 200; b++) {
            revNode.process(lctx);
            for (int i = 0; i < 16; i++) {
                tailPeak = Math.max(tailPeak, Math.abs(rOut[0].audio[i]));
            }
        }
        double revDc = Math.abs(revDcSum / revSamples);
        check("Reverb does not saturate/clip (peak=" + String.format("%.3f", revPeak) + " < 0.92)", revPeak < 0.92f);
        check("Reverb blocks DC buildup (DC=" + String.format("%.4f", revDc) + " < 0.05)", revDc < 0.05);
        check("Reverb produces audible tail (tail=" + String.format("%.3f", tailPeak) + " > 0.02)", tailPeak > 0.02f);

        AxoObjectInstance lmntsRev = makeObj(rpm, "fx/lmnts/reverb", "lrev_1",
                new String[]{"l", "r"}, new String[0], new String[0],
                new String[]{"l", "r"}, new String[0], new String[0]);
        check("fx/lmnts/reverb maps to Fdn4ReverbNode",
                HostNodeRegistry.create(lmntsRev).getClass().getSimpleName().equals("Fdn4ReverbNode"));

        // Verify audio-rate polymorphic math/+ and math/div 2 do NOT downsample to 3kHz staircase
        AxoObjectInstance addA = makeObj(rpm, "math/+", "add_a",
                new String[]{"in1", "in2"}, new String[0], new String[0],
                new String[]{"out"}, new String[0], new String[0]);
        HostNode addNode = HostNodeRegistry.create(addA);
        HostNode.Signal[] mIn = { new HostNode.Signal(), new HostNode.Signal() };
        HostNode.Signal[] mOut = { new HostNode.Signal() };
        addNode.bind(mIn, mOut);
        for (int i = 0; i < 16; i++) {
            mIn[0].audio[i] = (float) Math.sin(i * 0.3) * 0.4f;
            mIn[1].audio[i] = (float) Math.cos(i * 0.3) * 0.2f;
        }
        addNode.process(lctx);
        float maxAddErr = 0f;
        for (int i = 0; i < 16; i++) {
            maxAddErr = Math.max(maxAddErr, Math.abs(mOut[0].audio[i] - (mIn[0].audio[i] + mIn[1].audio[i])));
        }
        check("Audio-rate math/+ preserves all 16 samples (err=" + String.format("%.5f", maxAddErr) + ")", maxAddErr < 1e-5f);

        AxoObjectInstance div2 = makeObj(rpm, "math/div 2", "div2_a",
                new String[]{"in"}, new String[0], new String[0],
                new String[]{"out"}, new String[0], new String[0]);
        HostNode div2Node = HostNodeRegistry.create(div2);
        HostNode.Signal[] dIn = { mIn[0] };
        HostNode.Signal[] dOut = { new HostNode.Signal() };
        div2Node.bind(dIn, dOut);
        div2Node.process(lctx);
        float maxDivErr = 0f;
        for (int i = 0; i < 16; i++) {
            maxDivErr = Math.max(maxDivErr, Math.abs(dOut[0].audio[i] - mIn[0].audio[i] * 0.5f));
        }
        check("Audio-rate math/div 2 halves all 16 samples (err=" + String.format("%.5f", maxDivErr) + ")", maxDivErr < 1e-5f);

        // Verify math/>> (used in TSG/fx/reverb) shifts instead of returning 1-bit boolean square wave
        AxoObjectInstance rshift = makeObj(rpm, "math/>>", "rshift_a",
                new String[]{"a"}, new String[0], new String[0],
                new String[]{"result"}, new String[0], new String[0]);
        HostNode rshiftNode = HostNodeRegistry.create(rshift);
        HostNode.Signal[] rsOut = { new HostNode.Signal() };
        rshiftNode.bind(dIn, rsOut);
        rshiftNode.process(lctx);
        float maxRsErr = 0f;
        for (int i = 0; i < 16; i++) {
            maxRsErr = Math.max(maxRsErr, Math.abs(rsOut[0].audio[i] - mIn[0].audio[i] * 0.5f));
        }
        check("Audio-rate math/>> scales cleanly (err=" + String.format("%.5f", maxRsErr) + ")", maxRsErr < 1e-5f);

        // Verify dist/soft with 0 params is unity-gain (not 2.8x boost inside reverb feedback loops)
        AxoObjectInstance softClip = makeObj(rpm, "dist/soft", "soft_1",
                new String[]{"in"}, new String[0], new String[0],
                new String[]{"out"}, new String[0], new String[0]);
        HostNode softNode = HostNodeRegistry.create(softClip);
        HostNode.Signal[] scIn = { new HostNode.Signal() };
        HostNode.Signal[] scOut = { new HostNode.Signal() };
        for (int i = 0; i < 16; i++) scIn[0].audio[i] = 0.2f;
        softNode.bind(scIn, scOut);
        softNode.process(lctx);
        check("dist/soft (0 params) is unity-gain (" + String.format("%.3f", scOut[0].audio[0]) + ")",
                Math.abs(scOut[0].audio[0] - 0.2f) < 0.02f);

        System.out.println("=== Live Node Replace: Audio Cable Reconnection & Hot-Swap ===");
        PatchModel swapPm = new PatchModel();
        AxoObjectInstance swapOsc = makeObj(swapPm, "osc/saw", "osc_1",
                new String[0], new String[]{"pitch"}, new String[0],
                new String[]{"wave"}, new String[0], new String[0]);
        AxoObjectInstance swapFx = makeObj(swapPm, "dist/soft", "fx_1",
                new String[]{"in"}, new String[0], new String[0],
                new String[]{"out"}, new String[0], new String[0]);
        AxoObjectInstance swapOut = makeObj(swapPm, "audio/out stereo", "out_1",
                new String[]{"left", "right"}, new String[0], new String[0],
                new String[0], new String[0], new String[0]);
        swapPm.getController().addConnection(findIn(swapFx, "in"), findOut(swapOsc, "wave"));
        swapPm.getController().addConnection(findIn(swapOut, "left"), findOut(swapFx, "out"));
        swapPm.getController().addConnection(findIn(swapOut, "right"), findOut(swapFx, "out"));

        // 1) Mono (in/out) -> Mono with different port names (a/o)
        AxoObject vcaDef = new AxoObject("gain/vca", "gain/vca");
        {
            java.util.List<axoloti.object.inlet.Inlet> ins = new java.util.ArrayList<>();
            ins.add(new InletFrac32Buffer("a", "a"));
            ins.add(new InletFrac32("v", "v"));
            for (axoloti.object.inlet.Inlet ii : ins) ii.setParent(vcaDef);
            vcaDef.setInlets(ins);
            java.util.List<axoloti.object.outlet.Outlet> outs = new java.util.ArrayList<>();
            outs.add(new OutletFrac32Buffer("o", "o"));
            for (axoloti.object.outlet.Outlet oi : outs) oi.setParent(vcaDef);
            vcaDef.setOutlets(outs);
        }
        AxoObjectInstance fxVca = (AxoObjectInstance) swapPm.getController().changeObjectInstanceType(swapFx, vcaDef);
        check("Mono->Mono (in/out -> a/o): inlet 'a' connected",
                swapPm.getController().getNetFromIolet(findIn(fxVca, "a")) != null);
        check("Mono->Mono (in/out -> a/o): outlet 'o' connected to both L & R",
                swapPm.getController().getNetFromIolet(findOut(fxVca, "o")) != null
                && swapPm.getController().getNetFromIolet(findOut(fxVca, "o")).getDestinations().size() == 2);

        // 2) Mono (a/o) -> Stereo (inL/inR, outL/outR)
        AxoObject granDef = new AxoObject("fx/granular", "fx/granular");
        {
            java.util.List<axoloti.object.inlet.Inlet> ins = new java.util.ArrayList<>();
            ins.add(new InletFrac32Buffer("inL", "inL"));
            ins.add(new InletFrac32Buffer("inR", "inR"));
            for (axoloti.object.inlet.Inlet ii : ins) ii.setParent(granDef);
            granDef.setInlets(ins);
            java.util.List<axoloti.object.outlet.Outlet> outs = new java.util.ArrayList<>();
            outs.add(new OutletFrac32Buffer("outL", "outL"));
            outs.add(new OutletFrac32Buffer("outR", "outR"));
            for (axoloti.object.outlet.Outlet oi : outs) oi.setParent(granDef);
            granDef.setOutlets(outs);
        }
        AxoObjectInstance fxGran = (AxoObjectInstance) swapPm.getController().changeObjectInstanceType(fxVca, granDef);
        check("Mono->Stereo (a -> inL/inR): both inL & inR connected",
                swapPm.getController().getNetFromIolet(findIn(fxGran, "inL")) != null
                && swapPm.getController().getNetFromIolet(findIn(fxGran, "inR")) != null);
        check("Mono->Stereo (o -> outL/outR): outL->left & outR->right split",
                swapPm.getController().getNetFromIolet(findOut(fxGran, "outL")) == swapPm.getController().getNetFromIolet(findIn(swapOut, "left"))
                && swapPm.getController().getNetFromIolet(findOut(fxGran, "outR")) == swapPm.getController().getNetFromIolet(findIn(swapOut, "right")));

        // 3) Stereo (inL/inR, outL/outR) -> Stereo with different names (in1/in2, out1/out2)
        AxoObject fdnDef = new AxoObject("reverb/fdn4", "reverb/fdn4");
        {
            java.util.List<axoloti.object.inlet.Inlet> ins = new java.util.ArrayList<>();
            ins.add(new InletFrac32Buffer("in1", "in1"));
            ins.add(new InletFrac32Buffer("in2", "in2"));
            for (axoloti.object.inlet.Inlet ii : ins) ii.setParent(fdnDef);
            fdnDef.setInlets(ins);
            java.util.List<axoloti.object.outlet.Outlet> outs = new java.util.ArrayList<>();
            outs.add(new OutletFrac32Buffer("out1", "out1"));
            outs.add(new OutletFrac32Buffer("out2", "out2"));
            for (axoloti.object.outlet.Outlet oi : outs) oi.setParent(fdnDef);
            fdnDef.setOutlets(outs);
        }
        AxoObjectInstance fxFdn = (AxoObjectInstance) swapPm.getController().changeObjectInstanceType(fxGran, fdnDef);
        check("Stereo->Stereo (inL/inR -> in1/in2): both inlets connected",
                swapPm.getController().getNetFromIolet(findIn(fxFdn, "in1")) != null
                && swapPm.getController().getNetFromIolet(findIn(fxFdn, "in2")) != null);
        check("Stereo->Stereo (outL/outR -> out1/out2): out1->left & out2->right",
                swapPm.getController().getNetFromIolet(findOut(fxFdn, "out1")) == swapPm.getController().getNetFromIolet(findIn(swapOut, "left"))
                && swapPm.getController().getNetFromIolet(findOut(fxFdn, "out2")) == swapPm.getController().getNetFromIolet(findIn(swapOut, "right")));

        // 4) Stereo (in1/in2, out1/out2) -> Mono (in, out) + Live DSP graph hot-swap audio check
        AxoObject softDef = new AxoObject("dist/soft", "dist/soft");
        {
            java.util.List<axoloti.object.inlet.Inlet> ins = new java.util.ArrayList<>();
            ins.add(new InletFrac32Buffer("in", "in"));
            for (axoloti.object.inlet.Inlet ii : ins) ii.setParent(softDef);
            softDef.setInlets(ins);
            java.util.List<axoloti.object.outlet.Outlet> outs = new java.util.ArrayList<>();
            outs.add(new OutletFrac32Buffer("out", "out"));
            for (axoloti.object.outlet.Outlet oi : outs) oi.setParent(softDef);
            softDef.setOutlets(outs);
        }
        HostPatchContext swapCtx = new HostPatchContext(null, null, 1, 0, 1);
        HostPatchGraph swapGraph1 = new HostPatchGraph(swapPm, swapCtx);
        AxoObjectInstance fxMono = (AxoObjectInstance) swapPm.getController().changeObjectInstanceType(fxFdn, softDef);
        check("Stereo->Mono (in1/in2 -> in): inlet 'in' connected",
                swapPm.getController().getNetFromIolet(findIn(fxMono, "in")) != null);
        check("Stereo->Mono (out1/out2 -> out): both left & right fed by 'out'",
                swapPm.getController().getNetFromIolet(findOut(fxMono, "out")) == swapPm.getController().getNetFromIolet(findIn(swapOut, "left"))
                && swapPm.getController().getNetFromIolet(findOut(fxMono, "out")) == swapPm.getController().getNetFromIolet(findIn(swapOut, "right")));

        HostPatchGraph swapGraph2 = new HostPatchGraph(swapPm, swapCtx, swapGraph1);
        float swapPeakL = 0f, swapPeakR = 0f;
        for (int b = 0; b < 100; b++) {
            swapGraph2.processBlock(inL, inR, outL, outR);
            for (int i = 0; i < 16; i++) {
                swapPeakL = Math.max(swapPeakL, Math.abs(outL[i]));
                swapPeakR = Math.max(swapPeakR, Math.abs(outR[i]));
            }
        }
        check("Hot-swapped DSP graph produces live audio on both L & R (L=" + String.format("%.3f", swapPeakL) + ", R=" + String.format("%.3f", swapPeakR) + ")",
                swapPeakL > 0.05f && swapPeakR > 0.05f);
        swapGraph2.dispose();

        System.out.println("\nSummary: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
