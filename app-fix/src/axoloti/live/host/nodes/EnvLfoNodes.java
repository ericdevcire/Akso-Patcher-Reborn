package axoloti.live.host.nodes;

import axoloti.live.host.HostDspMath;
import axoloti.live.host.HostNode;
import axoloti.live.host.HostPatchContext;
import axoloti.patch.object.IAxoObjectInstance;

/**
 * Envelopes, LFOs, and Pulse generators (env/*, lfo/*, aksofix/lfo/*, pulse/*).
 */
public final class EnvLfoNodes {

    private EnvLfoNodes() {
    }

    public static HostNode create(IAxoObjectInstance inst, String t) {
        if (t.contains("lfo_morph")) {
            return new LfoMorphNode(inst);
        }
        if (t.startsWith("lfo/")) {
            return new BasicLfoNode(inst, t);
        }
        if (t.startsWith("env/follower")) {
            return new EnvFollowerNode(inst);
        }
        if (t.startsWith("env/adsr")) {
            return new AdsrNode(inst);
        }
        if (t.startsWith("env/ahd") || t.startsWith("env/hd") || t.startsWith("pulse/ahd") || t.startsWith("pulse/hd")) {
            return new AhdNode(inst, t.contains("ahd"));
        }
        if (t.startsWith("env/ad") || t.startsWith("env/d") || t.startsWith("pulse/d") || t.startsWith("env/line")) {
            return new AdNode(inst, t.contains("ad") || t.contains("line"));
        }
        if (t.startsWith("env/") || t.startsWith("pulse/")) {
            return new AdsrNode(inst);
        }
        return null;
    }

    private static final class AdsrNode extends HostNode {
        private enum Stage { IDLE, ATTACK, DECAY, SUSTAIN, RELEASE }

        private Stage stage = Stage.IDLE;
        private float level = 0f;
        private boolean prevGate = false;

        AdsrNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            boolean gate = hasInlet("gate") ? inBool("gate") : inBool(0);
            float aParam = paramAkso("a", paramAkso(0, -40f)) + (hasInlet("a") ? inAkso("a") : 0f);
            float dParam = paramAkso("d", paramAkso(1, 0f)) + (hasInlet("d") ? inAkso("d") : 0f);
            float sParam = HostDspMath.clamp(paramNorm("s", paramNorm(2, 0.7f)) + (hasInlet("s") ? inNorm("s") : 0f), 0f, 1f);
            float rParam = paramAkso("r", paramAkso(3, 10f)) + (hasInlet("r") ? inAkso("r") : 0f);

            if (gate && !prevGate) {
                stage = Stage.ATTACK;
            } else if (!gate && prevGate) {
                stage = Stage.RELEASE;
            }
            prevGate = gate;

            switch (stage) {
                case ATTACK: {
                    float aSec = HostDspMath.envParamToSeconds(aParam);
                    float step = 1.0f / Math.max(1.0f, aSec * HostDspMath.KR);
                    level += step;
                    if (level >= 1.0f) {
                        level = 1.0f;
                        stage = Stage.DECAY;
                    }
                    break;
                }
                case DECAY: {
                    float dSec = HostDspMath.envParamToSeconds(dParam);
                    float alpha = HostDspMath.kRateAlpha(dSec);
                    level += alpha * (sParam - level);
                    if (Math.abs(level - sParam) < 0.001f) {
                        level = sParam;
                        stage = Stage.SUSTAIN;
                    }
                    break;
                }
                case SUSTAIN:
                    level = sParam;
                    break;
                case RELEASE: {
                    float rSec = HostDspMath.envParamToSeconds(rParam);
                    float alpha = HostDspMath.kRateAlpha(rSec);
                    level -= alpha * level;
                    if (level < 0.0005f) {
                        level = 0f;
                        stage = Stage.IDLE;
                    }
                    break;
                }
                case IDLE:
                default:
                    level = 0f;
                    break;
            }
            setOutNorm(0, level);
        }
    }

    private static final class AhdNode extends HostNode {
        private final boolean hasAttack;
        private float level = 0f;
        private boolean rising = false;

        AhdNode(IAxoObjectInstance inst, boolean hasAttack) {
            super(inst);
            this.hasAttack = hasAttack;
        }

        @Override
        public void process(HostPatchContext ctx) {
            boolean gate = inBool(0);
            float aParam = hasAttack ? (paramAkso("a", paramAkso(0, -40f)) + (hasInlet("a") ? inAkso("a") : 0f)) : -64f;
            float dParam = paramAkso("d", paramAkso(hasAttack ? 1 : 0, 0f)) + (hasInlet("d") ? inAkso("d") : 0f);

            if (gate) {
                if (hasAttack) {
                    float aSec = HostDspMath.envParamToSeconds(aParam);
                    float step = 1.0f / Math.max(1.0f, aSec * HostDspMath.KR);
                    level = Math.min(1.0f, level + step);
                } else {
                    level = 1.0f;
                }
                rising = true;
            } else {
                float dSec = HostDspMath.envParamToSeconds(dParam);
                float alpha = HostDspMath.kRateAlpha(dSec);
                level -= alpha * level;
                if (level < 0.0005f) {
                    level = 0f;
                }
                rising = false;
            }
            setOutNorm(0, level);
        }
    }

    private static final class AdNode extends HostNode {
        private final boolean hasAttack;
        private float level = 0f;
        private boolean inAttack = false;
        private boolean prevTrig = false;

        AdNode(IAxoObjectInstance inst, boolean hasAttack) {
            super(inst);
            this.hasAttack = hasAttack;
        }

        @Override
        public void process(HostPatchContext ctx) {
            boolean trig = inBool(0);
            if (trig && !prevTrig) {
                if (hasAttack) {
                    inAttack = true;
                } else {
                    level = 1.0f;
                    inAttack = false;
                }
            }
            prevTrig = trig;

            float aParam = hasAttack ? paramAkso("a", paramAkso(0, -40f)) : -64f;
            float dParam = paramAkso("d", paramAkso(hasAttack ? 1 : 0, 0f));

            if (inAttack) {
                float aSec = HostDspMath.envParamToSeconds(aParam);
                float step = 1.0f / Math.max(1.0f, aSec * HostDspMath.KR);
                level += step;
                if (level >= 1.0f) {
                    level = 1.0f;
                    inAttack = false;
                }
            } else if (level > 0f) {
                float dSec = HostDspMath.envParamToSeconds(dParam);
                float alpha = HostDspMath.kRateAlpha(dSec);
                level -= alpha * level;
                if (level < 0.0005f) {
                    level = 0f;
                }
            }
            setOutNorm(0, level);
        }
    }

    private static final class EnvFollowerNode extends HostNode {
        private float env = 0f;

        EnvFollowerNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float[] in = inAudio(0);
            float peak = 0f;
            for (int i = 0; i < B; i++) {
                float a = Math.abs(in[i]);
                if (a > peak) {
                    peak = a;
                }
            }
            if (peak > env) {
                env += 0.25f * (peak - env);
            } else {
                env += 0.015f * (peak - env);
            }
            setOutNorm(0, env);
        }
    }

    private static final class BasicLfoNode extends HostNode {
        private final boolean isSaw;
        private final boolean isSawDown;
        private final boolean isSquare;
        private final boolean isLin;
        private double phase = 0.0;
        private boolean prevReset = false;

        BasicLfoNode(IAxoObjectInstance inst, String t) {
            super(inst);
            this.isSawDown = t.contains("saw down");
            this.isSaw = t.contains("saw") && !isSawDown;
            this.isSquare = t.contains("square");
            this.isLin = t.contains("lin");
        }

        @Override
        public void process(HostPatchContext ctx) {
            if (hasInlet("reset")) {
                boolean rst = inBool("reset");
                if (rst && !prevReset) {
                    phase = 0.0;
                }
                prevReset = rst;
            }
            float pitch = paramAkso("pitch", paramAkso("freq", paramAkso(0, 0f)))
                    + (hasInlet("pitch") ? inAkso("pitch") : inAkso(0));
            float freq = isLin ? Math.max(0.01f, Math.abs(pitch) * 0.5f) : HostDspMath.lfoPitchToFreq(pitch);
            phase = (phase + freq / HostDspMath.KR) % 1.0;

            if (isSquare) {
                boolean hi = phase < 0.5;
                setOutBool(0, hi);
            } else if (isSaw) {
                setOutNorm(0, (float) phase);
            } else if (isSawDown) {
                setOutNorm(0, (float) (1.0 - phase));
            } else {
                // Sine
                float s = (float) Math.sin(phase * HostDspMath.TWO_PI);
                setOutNorm(0, s);
            }
        }
    }

    private static final class LfoMorphNode extends HostNode {
        private double phase = 0.0;
        private boolean prevReset = false;

        LfoMorphNode(IAxoObjectInstance inst) {
            super(inst);
        }

        @Override
        public void process(HostPatchContext ctx) {
            if (hasInlet("reset")) {
                boolean rst = inBool("reset");
                if (rst && !prevReset) {
                    phase = 0.0;
                }
                prevReset = rst;
            }
            float pitch = paramAkso("pitch", paramAkso("rate", paramAkso(0, 0f))) + inAkso(0);
            float morph = HostDspMath.clamp(paramNorm("morph", paramNorm("wave", paramNorm(1, 0f))), 0f, 1f);
            float freq = HostDspMath.lfoPitchToFreq(pitch);
            phase = (phase + freq / HostDspMath.KR) % 1.0;

            float sine = (float) Math.sin(phase * HostDspMath.TWO_PI);
            float tri = (float) (phase < 0.5 ? (4.0 * phase - 1.0) : (3.0 - 4.0 * phase));
            float saw = (float) (2.0 * phase - 1.0);
            float sq = phase < 0.5 ? 1.0f : -1.0f;

            float m3 = morph * 3.0f;
            float val;
            if (m3 < 1.0f) {
                val = sine * (1f - m3) + tri * m3;
            } else if (m3 < 2.0f) {
                float k = m3 - 1f;
                val = tri * (1f - k) + saw * k;
            } else {
                float k = m3 - 2f;
                val = saw * (1f - k) + sq * k;
            }
            setOutNorm(0, val);
        }
    }
}
