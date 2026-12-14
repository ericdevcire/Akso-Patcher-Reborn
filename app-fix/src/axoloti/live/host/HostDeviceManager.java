package axoloti.live.host;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sound.midi.MidiDevice;
import javax.sound.midi.MidiSystem;
import javax.sound.midi.MidiUnavailableException;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.Line;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.Mixer;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;

/**
 * Enumerates and resolves host Audio (javax.sound.sampled) and MIDI
 * (javax.sound.midi) devices for standalone Live mode without an Akso Core.
 */
public final class HostDeviceManager {

    private static final Logger LOG = Logger.getLogger(HostDeviceManager.class.getName());

    public static final String SYSTEM_DEFAULT = "System Default";
    public static final String NONE = "None";
    public static final String ALL_MIDI_INPUTS = "All MIDI Inputs";

    public static final int SAMPLE_RATE = 48000;
    public static final int BUFSIZE = 16; // Akso k-rate block size (48000 / 16 = 3000 Hz)
    public static final int[] SUPPORTED_BUFFER_SIZES = {32, 64, 128, 256, 512, 1024};

    private HostDeviceManager() {
    }

    public static AudioFormat stereoFormat() {
        return new AudioFormat(SAMPLE_RATE, 16, 2, true, false);
    }

    public static AudioFormat monoFormat() {
        return new AudioFormat(SAMPLE_RATE, 16, 1, true, false);
    }

    /**
     * Lists available audio output device names, starting with "System Default".
     */
    public static List<String> listAudioOutputs() {
        List<String> out = new ArrayList<>();
        out.add(SYSTEM_DEFAULT);
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, stereoFormat());
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            try {
                Mixer m = AudioSystem.getMixer(mi);
                if (m.isLineSupported(info) || hasLineOfType(m.getSourceLineInfo(), SourceDataLine.class)) {
                    String name = mi.getName();
                    if (name != null && !name.isEmpty() && !out.contains(name)) {
                        out.add(name);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    /**
     * Lists available audio input device names, starting with "System Default" and "None".
     */
    public static List<String> listAudioInputs() {
        List<String> out = new ArrayList<>();
        out.add(SYSTEM_DEFAULT);
        out.add(NONE);
        DataLine.Info stereoInfo = new DataLine.Info(TargetDataLine.class, stereoFormat());
        DataLine.Info monoInfo = new DataLine.Info(TargetDataLine.class, monoFormat());
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            try {
                Mixer m = AudioSystem.getMixer(mi);
                if (m.isLineSupported(stereoInfo) || m.isLineSupported(monoInfo)
                        || hasLineOfType(m.getTargetLineInfo(), TargetDataLine.class)) {
                    String name = mi.getName();
                    if (name != null && !name.isEmpty() && !out.contains(name)) {
                        out.add(name);
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        return out;
    }

    private static boolean hasLineOfType(Line.Info[] infos, Class<?> cls) {
        if (infos == null) {
            return false;
        }
        for (Line.Info li : infos) {
            if (cls.isAssignableFrom(li.getLineClass())) {
                return true;
            }
        }
        return false;
    }

    /**
     * Lists available MIDI input device names (devices with transmitters).
     */
    public static List<String> listMidiInputs() {
        List<String> out = new ArrayList<>();
        out.add(ALL_MIDI_INPUTS);
        out.add(NONE);
        for (MidiDevice.Info info : MidiSystem.getMidiDeviceInfo()) {
            try {
                MidiDevice dev = MidiSystem.getMidiDevice(info);
                if (dev.getMaxTransmitters() != 0) {
                    String label = formatMidiDeviceName(info);
                    if (!out.contains(label)) {
                        out.add(label);
                    }
                }
            } catch (MidiUnavailableException | RuntimeException ignored) {
            }
        }
        return out;
    }

    /**
     * Lists available MIDI output device names (devices with receivers).
     */
    public static List<String> listMidiOutputs() {
        List<String> out = new ArrayList<>();
        out.add(NONE);
        for (MidiDevice.Info info : MidiSystem.getMidiDeviceInfo()) {
            try {
                MidiDevice dev = MidiSystem.getMidiDevice(info);
                if (dev.getMaxReceivers() != 0) {
                    String label = formatMidiDeviceName(info);
                    if (!out.contains(label)) {
                        out.add(label);
                    }
                }
            } catch (MidiUnavailableException | RuntimeException ignored) {
            }
        }
        return out;
    }

    public static String formatMidiDeviceName(MidiDevice.Info info) {
        if (info == null) {
            return "";
        }
        String name = info.getName() != null ? info.getName().trim() : "";
        String desc = info.getDescription() != null ? info.getDescription().trim() : "";
        if (name.isEmpty()) {
            return desc;
        }
        if (!desc.isEmpty() && !desc.equalsIgnoreCase(name) && !desc.equalsIgnoreCase("No details available")) {
            return name + " (" + desc + ")";
        }
        return name;
    }

    public static SourceDataLine openAudioOutput(String deviceName, AudioFormat fmt, int byteBufferSize)
            throws LineUnavailableException {
        DataLine.Info info = new DataLine.Info(SourceDataLine.class, fmt);
        if (deviceName != null && !deviceName.isEmpty() && !SYSTEM_DEFAULT.equals(deviceName)) {
            for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
                if (deviceName.equals(mi.getName())) {
                    Mixer m = AudioSystem.getMixer(mi);
                    if (m.isLineSupported(info)) {
                        SourceDataLine line = (SourceDataLine) m.getLine(info);
                        line.open(fmt, byteBufferSize);
                        return line;
                    }
                }
            }
            LOG.log(Level.WARNING, "[HostAudio] Output device not found: {0}, falling back to System Default", deviceName);
        }
        SourceDataLine line = (SourceDataLine) AudioSystem.getLine(info);
        line.open(fmt, byteBufferSize);
        return line;
    }

    public static TargetDataLine openAudioInput(String deviceName, int byteBufferSize) {
        if (NONE.equals(deviceName)) {
            return null;
        }
        AudioFormat[] candidates = {stereoFormat(), monoFormat()};
        boolean isDefault = (deviceName == null || deviceName.isEmpty() || SYSTEM_DEFAULT.equals(deviceName));
        if (!isDefault) {
            TargetDataLine line = tryOpenInputOnMixer(deviceName, candidates, byteBufferSize);
            if (line != null) {
                return line;
            }
            LOG.log(Level.WARNING, "[HostAudio] Input device not found or unsupported: {0}, falling back to System Default",
                    deviceName);
        }
        // On macOS, prefer the CoreAudio "Default Audio Device" mixer (trying stereo then mono)
        // before scanning all mixers; otherwise AudioSystem.getLine(stereo) skips a mono default mic
        // and picks an unrelated virtual stereo device (e.g. Teams Audio).
        TargetDataLine defLine = tryOpenInputOnMixer("Default Audio Device", candidates, byteBufferSize);
        if (defLine != null) {
            return defLine;
        }
        for (AudioFormat fmt : candidates) {
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, fmt);
            try {
                if (AudioSystem.isLineSupported(info)) {
                    TargetDataLine line = (TargetDataLine) AudioSystem.getLine(info);
                    line.open(fmt, byteBufferSize);
                    return line;
                }
            } catch (Throwable ex) {
                LOG.log(Level.FINE, "[HostAudio] Could not open default input format " + fmt + ": " + ex.getMessage());
            }
        }
        LOG.log(Level.WARNING, "[HostAudio] Could not open any audio input device (requested: {0})", deviceName);
        return null;
    }

    private static TargetDataLine tryOpenInputOnMixer(String mixerName, AudioFormat[] candidates, int byteBufferSize) {
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            if (!mixerName.equals(mi.getName())) {
                continue;
            }
            Mixer m = AudioSystem.getMixer(mi);
            for (AudioFormat fmt : candidates) {
                DataLine.Info info = new DataLine.Info(TargetDataLine.class, fmt);
                try {
                    if (m.isLineSupported(info)) {
                        TargetDataLine line = (TargetDataLine) m.getLine(info);
                        line.open(fmt, byteBufferSize);
                        return line;
                    }
                } catch (Throwable ex) {
                    LOG.log(Level.FINE, "[HostAudio] Could not open input on " + mixerName + " with " + fmt + ": " + ex.getMessage());
                }
            }
        }
        return null;
    }

    /**
     * Plays a short, gentle 440 Hz sine test tone on the chosen audio output device
     * on a background thread (non-blocking for Swing EDT).
     */
    public static void playTestTone(final String outputDeviceName) {
        Thread t = new Thread(() -> {
            SourceDataLine line = null;
            try {
                AudioFormat fmt = stereoFormat();
                int totalFrames = (int) (SAMPLE_RATE * 0.35);
                line = openAudioOutput(outputDeviceName, fmt, 4096);
                line.start();
                byte[] buf = new byte[1024 * 4];
                int frame = 0;
                while (frame < totalFrames) {
                    int n = Math.min(1024, totalFrames - frame);
                    for (int i = 0; i < n; i++) {
                        int idx = frame + i;
                        double env = 1.0;
                        int fade = SAMPLE_RATE / 40; // 25ms fade in/out
                        if (idx < fade) {
                            env = idx / (double) fade;
                        } else if (idx > totalFrames - fade) {
                            env = (totalFrames - idx) / (double) fade;
                        }
                        double s = Math.sin(2.0 * Math.PI * 440.0 * idx / SAMPLE_RATE) * 0.25 * env;
                        short pcm = (short) (s * 32767.0);
                        int off = i * 4;
                        buf[off] = (byte) (pcm & 0xFF);
                        buf[off + 1] = (byte) ((pcm >> 8) & 0xFF);
                        buf[off + 2] = (byte) (pcm & 0xFF);
                        buf[off + 3] = (byte) ((pcm >> 8) & 0xFF);
                    }
                    line.write(buf, 0, n * 4);
                    frame += n;
                }
                line.drain();
            } catch (Throwable ex) {
                LOG.log(Level.WARNING, "[HostAudio] Test tone failed: {0}", ex.getMessage());
            } finally {
                if (line != null) {
                    try {
                        line.stop();
                        line.close();
                    } catch (Throwable ignored) {
                    }
                }
            }
        }, "Akso-HostTestTone");
        t.setDaemon(true);
        t.start();
    }
}
