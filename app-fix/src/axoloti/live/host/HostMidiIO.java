package axoloti.live.host;

import axoloti.preferences.Preferences;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sound.midi.InvalidMidiDataException;
import javax.sound.midi.MidiDevice;
import javax.sound.midi.MidiMessage;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.MidiUnavailableException;
import javax.sound.midi.Receiver;
import javax.sound.midi.ShortMessage;
import javax.sound.midi.Transmitter;

/**
 * Real-time Host MIDI I/O using javax.sound.midi.
 * Receives hardware/virtual MIDI messages and UI keyboard events into a
 * lock-free queue consumed by the DSP thread, and sends midi/out/* messages
 * to the configured MIDI output device.
 */
public final class HostMidiIO {

    private static final Logger LOG = Logger.getLogger(HostMidiIO.class.getName());

    public static final class MidiEvent {
        public final int status;
        public final int data1;
        public final int data2;

        public MidiEvent(int status, int data1, int data2) {
            this.status = status & 0xFF;
            this.data1 = data1 & 0x7F;
            this.data2 = data2 & 0x7F;
        }
    }

    private final ConcurrentLinkedQueue<MidiEvent> inQueue = new ConcurrentLinkedQueue<>();
    private final List<MidiDevice> openedInputs = new ArrayList<>();
    private final List<Transmitter> openedTransmitters = new ArrayList<>();
    private MidiDevice openedOutput;
    private Receiver outputReceiver;

    public synchronized void start() {
        stop();
        Preferences prefs = Preferences.getPreferences();
        String midiInPref = prefs.getMidiInputDevice();
        String midiOutPref = prefs.getMidiOutputDevice();

        // 1. Open MIDI input(s)
        if (!HostDeviceManager.NONE.equals(midiInPref)) {
            boolean openAll = HostDeviceManager.ALL_MIDI_INPUTS.equals(midiInPref);
            for (MidiDevice.Info info : MidiSystem.getMidiDeviceInfo()) {
                try {
                    String label = HostDeviceManager.formatMidiDeviceName(info);
                    if (!openAll && !label.equals(midiInPref) && !info.getName().equals(midiInPref)) {
                        continue;
                    }
                    MidiDevice dev = MidiSystem.getMidiDevice(info);
                    if (dev.getMaxTransmitters() == 0) {
                        continue;
                    }
                    dev.open();
                    Transmitter tx = dev.getTransmitter();
                    tx.setReceiver(new Receiver() {
                        @Override
                        public void send(MidiMessage message, long timeStamp) {
                            if (message instanceof ShortMessage) {
                                ShortMessage sm = (ShortMessage) message;
                                inQueue.offer(new MidiEvent(sm.getStatus(), sm.getData1(), sm.getData2()));
                            } else {
                                byte[] bytes = message.getMessage();
                                if (bytes != null && bytes.length >= 1) {
                                    int st = bytes[0] & 0xFF;
                                    int d1 = bytes.length > 1 ? (bytes[1] & 0x7F) : 0;
                                    int d2 = bytes.length > 2 ? (bytes[2] & 0x7F) : 0;
                                    inQueue.offer(new MidiEvent(st, d1, d2));
                                }
                            }
                        }

                        @Override
                        public void close() {
                        }
                    });
                    openedInputs.add(dev);
                    openedTransmitters.add(tx);
                } catch (MidiUnavailableException | RuntimeException ex) {
                    LOG.log(Level.FINE, "[HostMidi] Could not open MIDI in {0}: {1}",
                            new Object[]{info.getName(), ex.getMessage()});
                }
            }
        }

        // 2. Open MIDI output
        if (midiOutPref != null && !midiOutPref.isEmpty() && !HostDeviceManager.NONE.equals(midiOutPref)) {
            for (MidiDevice.Info info : MidiSystem.getMidiDeviceInfo()) {
                try {
                    String label = HostDeviceManager.formatMidiDeviceName(info);
                    if (!label.equals(midiOutPref) && !info.getName().equals(midiOutPref)) {
                        continue;
                    }
                    MidiDevice dev = MidiSystem.getMidiDevice(info);
                    if (dev.getMaxReceivers() == 0) {
                        continue;
                    }
                    dev.open();
                    openedOutput = dev;
                    outputReceiver = dev.getReceiver();
                    break;
                } catch (MidiUnavailableException | RuntimeException ex) {
                    LOG.log(Level.WARNING, "[HostMidi] Could not open MIDI out {0}: {1}",
                            new Object[]{info.getName(), ex.getMessage()});
                }
            }
        }

        LOG.log(Level.INFO, "[HostMidi] Started (Inputs opened={0}, Output={1})",
                new Object[]{openedInputs.size(), openedOutput != null ? openedOutput.getDeviceInfo().getName() : "None"});
    }

    /**
     * Injects a MIDI message from UI widgets (KeyboardMicroGraph, KeyboardFrame).
     */
    public void injectMidi(int status, int data1, int data2) {
        inQueue.offer(new MidiEvent(status, data1, data2));
    }

    /**
     * Polls the next queued MIDI event on the DSP thread (returns null when empty).
     */
    public MidiEvent poll() {
        return inQueue.poll();
    }

    /**
     * Sends a MIDI message out to the configured MIDI output device.
     */
    public void sendMidiOut(int status, int data1, int data2) {
        Receiver rx = this.outputReceiver;
        if (rx == null) {
            return;
        }
        try {
            ShortMessage sm = new ShortMessage();
            int st = status & 0xFF;
            if (st >= 0xF8) {
                sm.setMessage(st);
            } else {
                sm.setMessage(st, data1 & 0x7F, data2 & 0x7F);
            }
            rx.send(sm, -1);
        } catch (InvalidMidiDataException | IllegalStateException ignored) {
        }
    }

    public synchronized void stop() {
        for (Transmitter tx : openedTransmitters) {
            try {
                tx.close();
            } catch (Throwable ignored) {
            }
        }
        openedTransmitters.clear();
        for (MidiDevice dev : openedInputs) {
            try {
                dev.close();
            } catch (Throwable ignored) {
            }
        }
        openedInputs.clear();
        if (outputReceiver != null) {
            try {
                outputReceiver.close();
            } catch (Throwable ignored) {
            }
            outputReceiver = null;
        }
        if (openedOutput != null) {
            try {
                openedOutput.close();
            } catch (Throwable ignored) {
            }
            openedOutput = null;
        }
        inQueue.clear();
    }
}
