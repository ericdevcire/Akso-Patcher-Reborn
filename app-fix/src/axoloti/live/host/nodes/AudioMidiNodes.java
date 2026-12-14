package axoloti.live.host.nodes;

import axoloti.live.host.HostDspMath;
import axoloti.live.host.HostNode;
import axoloti.live.host.HostPatchContext;
import axoloti.patch.object.IAxoObjectInstance;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Audio I/O and MIDI I/O nodes (audio/*, midi/in/*, midi/out/*).
 */
public final class AudioMidiNodes {

    private AudioMidiNodes() {
    }

    public static HostNode create(IAxoObjectInstance inst, String t) {
        if (t.startsWith("audio/out stereo") || t.contains("out_stereo")) {
            return new AudioOutStereo(inst);
        }
        if (t.startsWith("audio/out left")) {
            return new AudioOutMono(inst, true);
        }
        if (t.startsWith("audio/out right")) {
            return new AudioOutMono(inst, false);
        }
        if (t.startsWith("audio/in stereo")) {
            return new AudioInStereo(inst);
        }
        if (t.startsWith("audio/in left")) {
            return new AudioInMono(inst, true);
        }
        if (t.startsWith("audio/in right")) {
            return new AudioInMono(inst, false);
        }
        if (t.startsWith("audio/inconfig") || t.startsWith("audio/outconfig")) {
            return new NoOpNode(inst);
        }

        // MIDI IN
        if (t.startsWith("midi/in/keyb")) {
            return new MidiInKeyb(inst, t);
        }
        if (t.startsWith("midi/in/cc")) {
            return new MidiInCC(inst, t);
        }
        if (t.startsWith("midi/in/bend")) {
            return new MidiInBend(inst);
        }
        if (t.startsWith("midi/in/pgm")) {
            return new MidiInPgm(inst);
        }
        if (t.startsWith("midi/in/touch")) {
            return new MidiInTouch(inst);
        }
        if (t.startsWith("midi/in/clock")) {
            return new MidiInClock(inst);
        }
        if (t.startsWith("midi/in/monitor")) {
            return new NoOpNode(inst);
        }

        // MIDI OUT
        if (t.startsWith("midi/out/note")) {
            return new MidiOutNote(inst);
        }
        if (t.startsWith("midi/out/cc")) {
            return new MidiOutCC(inst);
        }
        if (t.startsWith("midi/out/bend")) {
            return new MidiOutBend(inst);
        }
        if (t.startsWith("midi/out/pgm")) {
            return new MidiOutPgm(inst);
        }
        if (t.startsWith("midi/out/")) {
            return new NoOpNode(inst);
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

    private static final class AudioOutStereo extends HostNode {
        private final AtomicInteger peakLBits = new AtomicInteger(0);
        private final AtomicInteger peakRBits = new AtomicInteger(0);
        private final float[] scaledL = new float[B];
        private final float[] scaledR = new float[B];

        AudioOutStereo(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] l = hasInlet("left") ? inAudio("left") : inAudio(0);
            float[] r = hasInlet("right") ? inAudio("right") : (inletCount() > 1 ? inAudio(1) : l);
            if (paramCount() > 0) {
                // Support audio/out_stereo_vol (frac32.u.map.squaregain + 12dB headroom)
                float v = Math.max(0f, paramNorm("volume", paramNorm(0, 0.5f)));
                float gain = v * v * 4.0f;
                for (int i = 0; i < B; i++) {
                    scaledL[i] = l[i] * gain;
                    scaledR[i] = r[i] * gain;
                }
                l = scaledL;
                r = scaledR;
            }
            ctx.addOutput(l, r);
            latchPeak(peakLBits, l);
            latchPeak(peakRBits, r);
        }

        @Override
        public void updateDisplays() {
            updateStereoVuDisplays(peakLBits, peakRBits);
        }
    }

    private static final class AudioOutMono extends HostNode {
        private final boolean left;
        private final AtomicInteger peakBits = new AtomicInteger(0);

        AudioOutMono(IAxoObjectInstance inst, boolean left) {
            super(inst);
            this.left = left;
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] in = inAudio(0);
            if (left) {
                ctx.addOutputLeft(in);
            } else {
                ctx.addOutputRight(in);
            }
            latchPeak(peakBits, in);
        }

        @Override
        public void updateDisplays() {
            dispFrac = consumePeak(peakBits) * 64.0f;
            super.updateDisplays();
        }
    }

    private static final class AudioInStereo extends HostNode {
        private final AtomicInteger peakLBits = new AtomicInteger(0);
        private final AtomicInteger peakRBits = new AtomicInteger(0);

        AudioInStereo(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] l = outAudio(0);
            float[] r = outAudio(1);
            System.arraycopy(ctx.inL, 0, l, 0, B);
            System.arraycopy(ctx.inR, 0, r, 0, B);
            syncOutAudioToAkso(0);
            syncOutAudioToAkso(1);
            latchPeak(peakLBits, l);
            latchPeak(peakRBits, r);
        }

        @Override
        public void updateDisplays() {
            updateStereoVuDisplays(peakLBits, peakRBits);
        }
    }

    private static final class AudioInMono extends HostNode {
        private final boolean left;
        private final AtomicInteger peakBits = new AtomicInteger(0);

        AudioInMono(IAxoObjectInstance inst, boolean left) {
            super(inst);
            this.left = left;
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] o = outAudio(0);
            System.arraycopy(left ? ctx.inL : ctx.inR, 0, o, 0, B);
            syncOutAudioToAkso(0);
            latchPeak(peakBits, o);
        }

        @Override
        public void updateDisplays() {
            dispFrac = consumePeak(peakBits) * 64.0f;
            super.updateDisplays();
        }
    }

    private static final class MidiInKeyb extends HostNode {
        private final boolean singleNoteMode;
        private final boolean hasZone;
        private int targetNote = 60;
        private int startNote = 0;
        private int endNote = 127;

        private float noteAkso = 0f;
        private boolean gate = false;
        private boolean gate2 = false;
        private boolean retrigPending = false;
        private float velocityAkso = 0f;
        private float releaseVelAkso = 0f;
        private float touchAkso = 0f;
        private int activeMidiNote = -1;

        MidiInKeyb(IAxoObjectInstance inst, String t) {
            super(inst);
            this.singleNoteMode = t.contains("keyb note");
            this.hasZone = t.contains("zone");
        }

        @Override
        public void init(HostPatchContext ctx) {
            if (singleNoteMode) {
                targetNote = attrInt("note", 60);
            }
            if (hasZone) {
                startNote = attrInt("startnote", 0);
                endNote = attrInt("endnote", 127);
            }
        }

        @Override
        public void onMidi(int status, int data1, int data2, HostPatchContext ctx) {
            int cmd = status & 0xF0;
            if (cmd == 0x90 && data2 > 0) {
                if (singleNoteMode && data1 != targetNote) {
                    return;
                }
                if (hasZone && (data1 < startNote || data1 > endNote)) {
                    return;
                }
                activeMidiNote = data1;
                noteAkso = HostDspMath.midiNoteToAksoPitch(data1);
                velocityAkso = HostDspMath.midiVelToAkso(data2);
                gate = true;
                retrigPending = true;
            } else if (cmd == 0x80 || (cmd == 0x90 && data2 == 0)) {
                if (singleNoteMode) {
                    if (data1 == targetNote) {
                        gate = false;
                        releaseVelAkso = HostDspMath.midiVelToAkso(data2);
                    }
                } else if (data1 == activeMidiNote) {
                    gate = false;
                    releaseVelAkso = HostDspMath.midiVelToAkso(data2);
                }
            } else if (cmd == 0xD0) {
                touchAkso = (data1 / 127.0f) * 64.0f;
            } else if (cmd == 0xA0 && data1 == activeMidiNote) {
                touchAkso = (data2 / 127.0f) * 64.0f;
            }
        }

        @Override
        public void process(HostPatchContext ctx) {
            // gate2 drops for one k-rate tick on retrigger (Axoloti convention)
            gate2 = gate && !retrigPending;
            retrigPending = false;

            if (singleNoteMode) {
                setOutBool("gate", gate);
                setOutAkso("velocity", velocityAkso);
                setOutAkso("releasevelocity", releaseVelAkso);
                if (outletCount() >= 1 && !hasNamedOutlet("gate")) {
                    setOutBool(0, gate);
                }
            } else {
                setOutAkso("note", noteAkso);
                setOutBool("gate", gate);
                setOutBool("gate2", gate2);
                setOutAkso("velocity", velocityAkso);
                setOutAkso("releasevelocity", releaseVelAkso);
                setOutAkso("touch", touchAkso);
                // Fallback positional mapping
                if (outletCount() >= 4 && !hasNamedOutlet("note")) {
                    setOutAkso(0, noteAkso);
                    setOutBool(1, gate);
                    setOutBool(2, gate2);
                    setOutAkso(3, velocityAkso);
                }
            }
        }

        private boolean hasNamedOutlet(String name) {
            // Check via setOutAkso/inlet naming: always safe since named setters no-op if missing
            return true;
        }
    }

    private static final class MidiInCC extends HostNode {
        private final boolean anyMode;
        private int targetCC = 1;
        private float valueAkso = 0f;
        private int lastCC = 0;
        private boolean trig = false;

        MidiInCC(IAxoObjectInstance inst, String t) {
            super(inst);
            this.anyMode = t.contains("any");
        }

        @Override
        public void init(HostPatchContext ctx) {
            targetCC = attrInt("cc", 1);
            valueAkso = attrInt("default", 0) * 0.5f;
        }

        @Override
        public void onMidi(int status, int data1, int data2, HostPatchContext ctx) {
            if ((status & 0xF0) == 0xB0) {
                if (anyMode || data1 == targetCC) {
                    lastCC = data1;
                    valueAkso = (data2 / 127.0f) * 64.0f;
                    trig = true;
                }
            }
        }

        @Override
        public void process(HostPatchContext ctx) {
            setOutAkso("midiCC", valueAkso);
            setOutAkso("value", valueAkso);
            setOutInt("cc", lastCC);
            setOutBool("trig", trig);
            if (outletCount() > 0) {
                setOutAkso(0, valueAkso);
            }
            if (outletCount() > 1) {
                setOutBool(1, trig);
            }
            trig = false;
        }
    }

    private static final class MidiInBend extends HostNode {
        private float bendAkso = 0f;
        private boolean trig = false;

        MidiInBend(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void onMidi(int status, int data1, int data2, HostPatchContext ctx) {
            if ((status & 0xF0) == 0xE0) {
                int val14 = (data2 << 7) | data1;
                bendAkso = ((val14 - 8192) / 8192.0f) * 64.0f;
                trig = true;
            }
        }

        @Override
        public void process(HostPatchContext ctx) {
            setOutAkso(0, bendAkso);
            if (outletCount() > 1) {
                setOutBool(1, trig);
            }
            trig = false;
        }
    }

    private static final class MidiInPgm extends HostNode {
        private int pgm = 0;
        private boolean trig = false;

        MidiInPgm(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void onMidi(int status, int data1, int data2, HostPatchContext ctx) {
            if ((status & 0xF0) == 0xC0) {
                pgm = data1;
                trig = true;
            }
        }

        @Override
        public void process(HostPatchContext ctx) {
            setOutInt(0, pgm);
            if (outletCount() > 1) {
                setOutBool(1, trig);
            }
            trig = false;
        }
    }

    private static final class MidiInTouch extends HostNode {
        private float touchAkso = 0f;
        private boolean trig = false;

        MidiInTouch(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void onMidi(int status, int data1, int data2, HostPatchContext ctx) {
            if ((status & 0xF0) == 0xD0) {
                touchAkso = (data1 / 127.0f) * 64.0f;
                trig = true;
            }
        }

        @Override
        public void process(HostPatchContext ctx) {
            setOutAkso(0, touchAkso);
            if (outletCount() > 1) {
                setOutBool(1, trig);
            }
            trig = false;
        }
    }

    private static final class MidiInClock extends HostNode {
        private boolean active = false;
        private int pos24 = 0;

        MidiInClock(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void onMidi(int status, int data1, int data2, HostPatchContext ctx) {
            if (status == 0xFA) {
                active = true;
                pos24 = 0;
            } else if (status == 0xFB) {
                active = true;
            } else if (status == 0xFC) {
                active = false;
            } else if (status == 0xF8 && active) {
                pos24++;
            }
        }

        @Override
        public void process(HostPatchContext ctx) {
            setOutBool("active", active);
            setOutInt("pos4ppq", pos24 / 6);
            setOutInt("pos24ppq", pos24);
        }
    }

    private static final class MidiOutNote extends HostNode {
        private boolean prevTrig = false;
        private int lastNote = 60;
        private int channel = 0;

        MidiOutNote(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            channel = Math.max(0, Math.min(15, attrInt("channel", 1) - 1));
        }

        @Override
        public void process(HostPatchContext ctx) {
            boolean trig = hasInlet("trig") ? inBool("trig") : inBool(2);
            if (trig && !prevTrig) {
                int note = HostDspMath.clampInt(Math.round(64.0f + (hasInlet("note") ? inAkso("note") : inAkso(0))), 0, 127);
                int vel = HostDspMath.clampInt(Math.round((hasInlet("velo") ? inNorm("velo") : inNorm(1)) * 127.0f), 1, 127);
                lastNote = note;
                if (ctx.midiIO != null) {
                    ctx.midiIO.sendMidiOut(0x90 | channel, note, vel);
                }
            } else if (!trig && prevTrig) {
                if (ctx.midiIO != null) {
                    ctx.midiIO.sendMidiOut(0x80 | channel, lastNote, 0);
                }
            }
            prevTrig = trig;
        }
    }

    private static final class MidiOutCC extends HostNode {
        private int lastVal = -1;
        private int channel = 0;
        private int cc = 1;

        MidiOutCC(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            channel = Math.max(0, Math.min(15, attrInt("channel", 1) - 1));
            cc = HostDspMath.clampInt(attrInt("cc", 1), 0, 127);
        }

        @Override
        public void process(HostPatchContext ctx) {
            int val = HostDspMath.clampInt(Math.round(inNorm(0) * 127.0f), 0, 127);
            boolean trig = hasInlet("trig") ? inBool("trig") : (val != lastVal);
            if (trig && val != lastVal) {
                lastVal = val;
                if (ctx.midiIO != null) {
                    ctx.midiIO.sendMidiOut(0xB0 | channel, cc, val);
                }
            }
        }
    }

    private static final class MidiOutBend extends HostNode {
        private int lastBend = 8192;
        private int channel = 0;

        MidiOutBend(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            channel = Math.max(0, Math.min(15, attrInt("channel", 1) - 1));
        }

        @Override
        public void process(HostPatchContext ctx) {
            int bend = HostDspMath.clampInt(Math.round((inNorm(0) * 0.5f + 0.5f) * 16383.0f), 0, 16383);
            if (bend != lastBend) {
                lastBend = bend;
                if (ctx.midiIO != null) {
                    ctx.midiIO.sendMidiOut(0xE0 | channel, bend & 0x7F, (bend >> 7) & 0x7F);
                }
            }
        }
    }

    private static final class MidiOutPgm extends HostNode {
        private boolean prevTrig = false;
        private int channel = 0;

        MidiOutPgm(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void init(HostPatchContext ctx) {
            channel = Math.max(0, Math.min(15, attrInt("channel", 1) - 1));
        }

        @Override
        public void process(HostPatchContext ctx) {
            boolean trig = hasInlet("trig") ? inBool("trig") : inBool(1);
            if (trig && !prevTrig) {
                int pgm = HostDspMath.clampInt(inInt(0), 0, 127);
                if (ctx.midiIO != null) {
                    ctx.midiIO.sendMidiOut(0xC0 | channel, pgm, 0);
                }
            }
            prevTrig = trig;
        }
    }
}
