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

        System.out.println("=== 4. Custom aksofix/* nodes synthesis check ===");
        String[] customTypes = {
            "aksofix/osc/osc_morph",
            "aksofix/filter/vcf_character",
            "aksofix/lfo/lfo_morph",
            "aksofix/fx/granular",
            "aksofix/ctrl/automation",
            "aksofix/nam/amp",
            "aksofix/nam/cab",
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
        String[] oscTypes = {"osc/sine", "osc/saw", "osc/square", "osc/tri", "aksofix/osc/osc_morph"};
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
            if ("osc/sine".equals(ot) || "aksofix/osc/osc_morph".equals(ot)) {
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

        System.out.println("\nSummary: " + passed + " passed, " + failed + " failed");
        if (failed > 0) {
            System.exit(1);
        }
    }
}
