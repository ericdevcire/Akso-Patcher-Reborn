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

    public static AudioFormat pcmFormat(int channels) {
        return new AudioFormat(SAMPLE_RATE, 16, Math.max(1, channels), true, false);
    }

    public static AudioFormat stereoFormat() {
        return pcmFormat(2);
    }

    public static AudioFormat monoFormat() {
        return pcmFormat(1);
    }

    /**
     * Represents a selectable 1-based channel pair (e.g. 1-2, 3-4) or mono channel (e.g. 1 (Mono)).
     */
    public static final class ChannelPair {
        public final int startChannel; // 1-based
        public final int channelCount; // 1 or 2

        public ChannelPair(int startChannel, int channelCount) {
            this.startChannel = Math.max(1, startChannel);
            this.channelCount = Math.max(1, Math.min(2, channelCount));
        }

        @Override
        public String toString() {
            if (channelCount == 1) {
                return startChannel + " (Mono)";
            }
            return startChannel + "-" + (startChannel + 1);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof ChannelPair)) return false;
            ChannelPair other = (ChannelPair) o;
            return startChannel == other.startChannel && channelCount == other.channelCount;
        }

        @Override
        public int hashCode() {
            return startChannel * 31 + channelCount;
        }
    }

    /**
     * Returns the maximum number of input channels supported by the given audio input device.
     */
    public static int getAudioInputChannels(String deviceName) {
        if (NONE.equals(deviceName)) {
            return 0;
        }
        int ch = queryMixerMaxChannels(deviceName, TargetDataLine.class);
        return ch > 0 ? ch : 2;
    }

    /**
     * Returns the maximum number of output channels supported by the given audio output device.
     */
    public static int getAudioOutputChannels(String deviceName) {
        int ch = queryMixerMaxChannels(deviceName, SourceDataLine.class);
        return ch > 0 ? ch : 2;
    }

    /**
     * Builds selectable stereo pairs (1-2, 3-4, ...) or mono channel entries for a device channel count.
     */
    public static List<ChannelPair> listChannelPairs(int totalChannels) {
        List<ChannelPair> pairs = new ArrayList<>();
        if (totalChannels <= 0) {
            return pairs;
        }
        if (totalChannels == 1) {
            pairs.add(new ChannelPair(1, 1));
            return pairs;
        }
        for (int ch = 1; ch <= totalChannels; ch += 2) {
            int count = (ch + 1 <= totalChannels) ? 2 : 1;
            pairs.add(new ChannelPair(ch, count));
        }
        return pairs;
    }

    private static int queryMixerMaxChannels(String deviceName, Class<?> lineClass) {
        boolean isDefault = (deviceName == null || deviceName.isEmpty() || SYSTEM_DEFAULT.equals(deviceName));
        String targetName = isDefault ? "Default Audio Device" : deviceName;
        int max = findMaxChannelsOnMixer(targetName, lineClass);
        if (max > 0 || !isDefault) {
            return max;
        }
        // Fallback: scan first mixer that supports the requested line class
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            try {
                Mixer m = AudioSystem.getMixer(mi);
                Line.Info[] infos = (lineClass == TargetDataLine.class)
                        ? m.getTargetLineInfo() : m.getSourceLineInfo();
                int ch = extractMaxChannels(infos, lineClass);
                if (ch > 0) {
                    return ch;
                }
            } catch (Throwable ignored) {
            }
        }
        return 0;
    }

    private static int findMaxChannelsOnMixer(String mixerName, Class<?> lineClass) {
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            if (!mixerName.equals(mi.getName())) {
                continue;
            }
            try {
                Mixer m = AudioSystem.getMixer(mi);
                Line.Info[] infos = (lineClass == TargetDataLine.class)
                        ? m.getTargetLineInfo() : m.getSourceLineInfo();
                int ch = extractMaxChannels(infos, lineClass);
                if (ch > 0) {
                    return ch;
                }
            } catch (Throwable ignored) {
            }
        }
        return 0;
    }

    private static int extractMaxChannels(Line.Info[] infos, Class<?> lineClass) {
        int max = 0;
        if (infos == null) {
            return 0;
        }
        for (Line.Info li : infos) {
            if (!lineClass.isAssignableFrom(li.getLineClass())) {
                continue;
            }
            if (li instanceof DataLine.Info) {
                for (AudioFormat f : ((DataLine.Info) li).getFormats()) {
                    int c = f.getChannels();
                    if (c != AudioSystem.NOT_SPECIFIED && c > max) {
                        max = c;
                    }
                }
            }
        }
        return max;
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

    /**
     * Opens an audio output line supporting the requested 1-based start channel.
     * Uses lightweight stereo (2 ch) for channels 1-2, and opens the device's full
     * multichannel format when startChannel > 1 (e.g. 3-4, 5-6 on multichannel interfaces).
     */
    public static SourceDataLine openAudioOutputForChannel(String deviceName, int startChannel, int bufferFrames)
            throws LineUnavailableException {
        int channels = 2;
        if (startChannel > 1) {
            int maxCh = getAudioOutputChannels(deviceName);
            if (maxCh >= startChannel) {
                channels = maxCh;
            }
        }
        int frameBytes = channels * 2;
        // CoreAudio DirectAudioDevice needs >= 512 frames headroom to avoid stalling at small buffer sizes.
        int lineBufferBytes = Math.max(512 * frameBytes, bufferFrames * frameBytes * 4);
        if (channels > 2) {
            try {
                return openAudioOutput(deviceName, pcmFormat(channels), lineBufferBytes);
            } catch (Throwable ex) {
                LOG.log(Level.WARNING, "[HostAudio] Multichannel output (" + channels + " ch) failed on "
                        + deviceName + ", falling back to stereo: " + ex.getMessage());
            }
        }
        int stereoBytes = Math.max(2048, bufferFrames * 4 * 4);
        return openAudioOutput(deviceName, stereoFormat(), stereoBytes);
    }

    public static TargetDataLine openAudioInput(String deviceName, int byteBufferSize) {
        return openAudioInputForChannel(deviceName, 1, Math.max(32, byteBufferSize / 16));
    }

    /**
     * Opens an audio input line supporting the requested 1-based start channel.
     * Opens the device's multichannel format when startChannel > 1 (e.g. 3-4, 5-6),
     * or stereo/mono for channels 1-2.
     */
    public static TargetDataLine openAudioInputForChannel(String deviceName, int startChannel, int bufferFrames) {
        if (NONE.equals(deviceName)) {
            return null;
        }
        boolean isDefault = (deviceName == null || deviceName.isEmpty() || SYSTEM_DEFAULT.equals(deviceName));
        List<AudioFormat> candidateList = new ArrayList<>();
        if (startChannel > 1) {
            int maxCh = getAudioInputChannels(deviceName);
            if (maxCh >= startChannel) {
                candidateList.add(pcmFormat(maxCh));
            }
        }
        candidateList.add(stereoFormat());
        candidateList.add(monoFormat());
        AudioFormat[] candidates = candidateList.toArray(new AudioFormat[0]);

        if (!isDefault) {
            TargetDataLine line = tryOpenInputOnMixer(deviceName, candidates, bufferFrames);
            if (line != null) {
                return line;
            }
            LOG.log(Level.WARNING, "[HostAudio] Input device not found or unsupported: {0}, falling back to System Default",
                    deviceName);
        }
        // On macOS, prefer the CoreAudio "Default Audio Device" mixer (trying stereo then mono)
        // before scanning all mixers; otherwise AudioSystem.getLine(stereo) skips a mono default mic
        // and picks an unrelated virtual stereo device (e.g. Teams Audio).
        TargetDataLine defLine = tryOpenInputOnMixer("Default Audio Device", candidates, bufferFrames);
        if (defLine != null) {
            return defLine;
        }
        for (AudioFormat fmt : candidates) {
            DataLine.Info info = new DataLine.Info(TargetDataLine.class, fmt);
            try {
                if (AudioSystem.isLineSupported(info)) {
                    int frameBytes = fmt.getFrameSize();
                    int bytes = Math.max(1024 * frameBytes, bufferFrames * frameBytes * 4);
                    TargetDataLine line = (TargetDataLine) AudioSystem.getLine(info);
                    line.open(fmt, bytes);
                    return line;
                }
            } catch (Throwable ex) {
                LOG.log(Level.FINE, "[HostAudio] Could not open default input format " + fmt + ": " + ex.getMessage());
            }
        }
        LOG.log(Level.WARNING, "[HostAudio] Could not open any audio input device (requested: {0})", deviceName);
        return null;
    }

    private static TargetDataLine tryOpenInputOnMixer(String mixerName, AudioFormat[] candidates, int bufferFrames) {
        for (Mixer.Info mi : AudioSystem.getMixerInfo()) {
            if (!mixerName.equals(mi.getName())) {
                continue;
            }
            Mixer m = AudioSystem.getMixer(mi);
            for (AudioFormat fmt : candidates) {
                DataLine.Info info = new DataLine.Info(TargetDataLine.class, fmt);
                try {
                    if (m.isLineSupported(info)) {
                        int frameBytes = fmt.getFrameSize();
                        int bytes = Math.max(1024 * frameBytes, bufferFrames * frameBytes * 4);
                        TargetDataLine line = (TargetDataLine) m.getLine(info);
                        line.open(fmt, bytes);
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
        playTestTone(outputDeviceName, 1);
    }

    /**
     * Plays a short, gentle 440 Hz sine test tone on the chosen audio output device
     * and 1-based channel pair (e.g. 1 for 1-2, 3 for 3-4) on a background thread.
     */
    public static void playTestTone(final String outputDeviceName, final int startChannel) {
        Thread t = new Thread(() -> {
            SourceDataLine line = null;
            try {
                int totalFrames = (int) (SAMPLE_RATE * 0.35);
                line = openAudioOutputForChannel(outputDeviceName, startChannel, 512);
                int chCount = line.getFormat().getChannels();
                int frameBytes = chCount * 2;
                int chL = (startChannel - 1 >= 0 && startChannel - 1 < chCount) ? (startChannel - 1) : 0;
                int chR = (chL + 1 < chCount) ? (chL + 1) : chL;
                line.start();
                byte[] buf = new byte[1024 * frameBytes];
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
                        int baseOff = i * frameBytes;
                        int offL = baseOff + chL * 2;
                        buf[offL] = (byte) (pcm & 0xFF);
                        buf[offL + 1] = (byte) ((pcm >> 8) & 0xFF);
                        if (chR != chL) {
                            int offR = baseOff + chR * 2;
                            buf[offR] = (byte) (pcm & 0xFF);
                            buf[offR + 1] = (byte) ((pcm >> 8) & 0xFF);
                        }
                    }
                    line.write(buf, 0, n * frameBytes);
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
