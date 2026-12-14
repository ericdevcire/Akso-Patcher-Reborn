package axoloti.live.host;

import axoloti.preferences.Preferences;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import javax.sound.sampled.TargetDataLine;

/**
 * Real-time Host Audio I/O using javax.sound.sampled at 48 kHz stereo,
 * slicing host buffers into Akso-native 16-sample k-rate blocks (3000 Hz).
 */
public final class HostAudioIO {

    private static final Logger LOG = Logger.getLogger(HostAudioIO.class.getName());

    @FunctionalInterface
    public interface BlockProcessor {
        /**
         * Processes one Akso k-rate block of BUFSIZE (16) samples.
         *
         * @param inL  stereo left input (length 16, range [-1, 1])
         * @param inR  stereo right input (length 16, range [-1, 1])
         * @param outL stereo left output (length 16, range [-1, 1], pre-zeroed)
         * @param outR stereo right output (length 16, range [-1, 1], pre-zeroed)
         */
        void processBlock(float[] inL, float[] inR, float[] outL, float[] outR);
    }

    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicInteger dspLoadPct = new AtomicInteger(0);
    private Thread audioThread;
    private volatile SourceDataLine outLine;
    private volatile TargetDataLine inLine;

    public int getDspLoadPct() {
        return dspLoadPct.get();
    }

    public boolean isRunning() {
        return running.get();
    }

    public synchronized void start(BlockProcessor processor) throws LineUnavailableException {
        stop();
        Preferences prefs = Preferences.getPreferences();
        String outDev = prefs.getAudioOutputDevice();
        String inDev = prefs.getAudioInputDevice();
        int bufferFrames = prefs.getAudioBufferSize();
        // Ensure multiple of BUFSIZE (16), down to 32 frames
        bufferFrames = Math.max(32, (bufferFrames / HostDeviceManager.BUFSIZE) * HostDeviceManager.BUFSIZE);

        AudioFormat stereo = HostDeviceManager.stereoFormat();
        // macOS CoreAudio DirectAudioDevice stalls below 2048 bytes (512 frames); keep >= 4x headroom above that.
        int lineBufferBytes = Math.max(2048, bufferFrames * 4 * 4);
        int inputBufferBytes = Math.max(4096, lineBufferBytes);

        SourceDataLine sLine = HostDeviceManager.openAudioOutput(outDev, stereo, lineBufferBytes);
        TargetDataLine tLine = HostDeviceManager.openAudioInput(inDev, inputBufferBytes);

        // Pre-fill one buffer of silence before starting CoreAudio to prevent startup glitch
        byte[] prefill = new byte[bufferFrames * 4];
        sLine.start();
        sLine.write(prefill, 0, prefill.length);
        if (tLine != null) {
            try {
                tLine.start();
            } catch (Throwable ex) {
                LOG.log(Level.WARNING, "[HostAudio] Could not start audio input: {0}", ex.getMessage());
                try {
                    tLine.close();
                } catch (Throwable ignored) {
                }
                tLine = null;
            }
        }

        this.outLine = sLine;
        this.inLine = tLine;
        running.set(true);

        final int framesPerWrite = bufferFrames;
        final TargetDataLine finalIn = tLine;
        final SourceDataLine finalOut = sLine;
        final boolean inIsStereo = (finalIn != null && finalIn.getFormat().getChannels() >= 2);

        audioThread = new Thread(() -> runLoop(processor, finalOut, finalIn, inIsStereo, framesPerWrite),
                "Akso-HostAudio-DSP");
        audioThread.setPriority(Thread.MAX_PRIORITY);
        audioThread.setDaemon(true);
        audioThread.start();
        LOG.log(Level.INFO, "[HostAudio] Started (Out={0}, In={1}, Buffer={2} frames @ 48kHz)",
                new Object[]{outDev, finalIn != null ? inDev : "None", framesPerWrite});
    }

    private void runLoop(BlockProcessor processor, SourceDataLine sLine, TargetDataLine tLine,
            boolean inIsStereo, int framesPerWrite) {
        final int B = HostDeviceManager.BUFSIZE;
        final int blocksPerBuffer = framesPerWrite / B;
        final byte[] outBytes = new byte[framesPerWrite * 4];
        final int inFrameBytes = inIsStereo ? 4 : 2;
        final byte[] inBytes = (tLine != null) ? new byte[framesPerWrite * inFrameBytes] : null;
        // CoreAudio delivers capture data in ~512-frame bursts; only drain truly stale backlog (> 2048 frames).
        final int maxInputBacklogBytes = Math.max(inBytes != null ? inBytes.length * 4 : 0, 2048 * inFrameBytes);

        final float[] inL = new float[B];
        final float[] inR = new float[B];
        final float[] outL = new float[B];
        final float[] outR = new float[B];

        final double bufferDurationNs = (framesPerWrite * 1_000_000_000.0) / HostDeviceManager.SAMPLE_RATE;
        double smoothedLoad = 0.0;

        while (running.get()) {
            // 1. Read audio input if available (non-blocking if starved, drain stale backlog to keep latency low)
            boolean hasInput = false;
            if (tLine != null && inBytes != null) {
                int avail = tLine.available();
                while (avail > maxInputBacklogBytes) {
                    int skipped = tLine.read(inBytes, 0, inBytes.length);
                    if (skipped <= 0) {
                        break;
                    }
                    avail -= skipped;
                }
                if (avail >= inBytes.length) {
                    int read = tLine.read(inBytes, 0, inBytes.length);
                    hasInput = (read == inBytes.length);
                }
            }

            long t0 = System.nanoTime();

            // 2. Process blocks of 16 samples
            for (int blk = 0; blk < blocksPerBuffer; blk++) {
                int baseFrame = blk * B;
                if (hasInput) {
                    for (int i = 0; i < B; i++) {
                        int fIdx = baseFrame + i;
                        if (inIsStereo) {
                            int off = fIdx * 4;
                            short l = (short) ((inBytes[off] & 0xFF) | (inBytes[off + 1] << 8));
                            short r = (short) ((inBytes[off + 2] & 0xFF) | (inBytes[off + 3] << 8));
                            inL[i] = l / 32768.0f;
                            inR[i] = r / 32768.0f;
                        } else {
                            int off = fIdx * 2;
                            short m = (short) ((inBytes[off] & 0xFF) | (inBytes[off + 1] << 8));
                            float v = m / 32768.0f;
                            inL[i] = v;
                            inR[i] = v;
                        }
                        outL[i] = 0f;
                        outR[i] = 0f;
                    }
                } else {
                    for (int i = 0; i < B; i++) {
                        inL[i] = 0f;
                        inR[i] = 0f;
                        outL[i] = 0f;
                        outR[i] = 0f;
                    }
                }

                try {
                    processor.processBlock(inL, inR, outL, outR);
                } catch (Throwable ex) {
                    LOG.log(Level.WARNING, "[HostAudio] DSP block error: {0}", ex.getMessage());
                }

                // 3. Soft-limit, NaN-guard, and pack 16-bit PCM stereo
                for (int i = 0; i < B; i++) {
                    float l = sanitizeAndLimit(outL[i]);
                    float r = sanitizeAndLimit(outR[i]);
                    short pl = (short) (l * 32767.0f);
                    short pr = (short) (r * 32767.0f);
                    int off = (baseFrame + i) * 4;
                    outBytes[off] = (byte) (pl & 0xFF);
                    outBytes[off + 1] = (byte) ((pl >> 8) & 0xFF);
                    outBytes[off + 2] = (byte) (pr & 0xFF);
                    outBytes[off + 3] = (byte) ((pr >> 8) & 0xFF);
                }
            }

            long elapsed = System.nanoTime() - t0;
            double instantLoad = (elapsed / bufferDurationNs) * 100.0;
            smoothedLoad = smoothedLoad * 0.85 + instantLoad * 0.15;
            dspLoadPct.set(Math.max(0, Math.min(100, (int) Math.round(smoothedLoad))));

            // 4. Write to hardware output line (paces the thread naturally)
            if (running.get()) {
                try {
                    sLine.write(outBytes, 0, outBytes.length);
                } catch (Throwable ex) {
                    if (running.get()) {
                        LOG.log(Level.WARNING, "[HostAudio] Output write failed: {0}", ex.getMessage());
                    }
                    break;
                }
            }
        }
    }

    private static float sanitizeAndLimit(float x) {
        if (Float.isNaN(x) || Float.isInfinite(x)) {
            return 0f;
        }
        if (x > 1.0f || x < -1.0f) {
            // Smooth soft saturation beyond +-1.0
            return (float) Math.tanh(x);
        }
        return x;
    }

    public synchronized void stop() {
        running.set(false);
        dspLoadPct.set(0);
        SourceDataLine s = this.outLine;
        this.outLine = null;
        if (s != null) {
            try {
                s.stop();
                s.flush();
                s.close();
            } catch (Throwable ignored) {
            }
        }
        TargetDataLine t = this.inLine;
        this.inLine = null;
        if (t != null) {
            try {
                t.stop();
                t.flush();
                t.close();
            } catch (Throwable ignored) {
            }
        }
        Thread th = this.audioThread;
        this.audioThread = null;
        if (th != null && th != Thread.currentThread()) {
            try {
                th.join(500);
            } catch (InterruptedException ignored) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
