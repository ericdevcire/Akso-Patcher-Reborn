package axoloti.live.host.nodes;

import axoloti.live.host.HostDspMath;
import axoloti.live.host.HostNode;
import axoloti.live.host.HostPatchContext;
import axoloti.patch.object.IAxoObjectInstance;

/**
 * Envelopes, LFOs, and Pulse generators (env/*, lfo/*, REBORN/lfo/*, pulse/*).
 */
public final class EnvLfoNodes {

    private EnvLfoNodes() {
    }

    public static HostNode create(IAxoObjectInstance inst, String t) {
        if (t.contains("lfo_morph")) {
            return new LfoMorphNode(inst);
        }
        if (t.contains("drift_quad")) {
            return new DriftQuadNode(inst);
        }
        if (t.contains("adsr_chance")) {
            return new AdsrChanceNode(inst);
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

    private static final class DriftQuadNode extends HostNode {
        private static final int N_CH = 4;
        private static final int CYCLE_LEN = 8;

        private final double[] phase = new double[N_CH];
        private final float[] startVal = new float[N_CH];
        private final float[] targetVal = new float[N_CH];
        private final float[] stepMul = { 1f, 1f, 1f, 1f };
        private final int[] stepIdx = new int[N_CH];
        private final float[][] loopVals = new float[N_CH][CYCLE_LEN];
        private final java.util.Random[] rngs = new java.util.Random[N_CH];
        private boolean prevReset = false;

        DriftQuadNode(IAxoObjectInstance inst) {
            super(inst);
            for (int c = 0; c < N_CH; c++) {
                rngs[c] = new java.util.Random(0x2468ACE1L + c * 7919L);
                phase[c] = c * 0.25;
                for (int k = 0; k < CYCLE_LEN; k++) {
                    loopVals[c][k] = rngs[c].nextFloat() * 2.0f - 1.0f;
                }
                startVal[c] = loopVals[c][0];
                targetVal[c] = loopVals[c][1];
            }
        }

        private static float shapeEase(float t, float ease) {
            if (t <= 0f) return 0f;
            if (t >= 1f) return 1f;
            float smooth = 0.5f * (1.0f - (float) Math.cos(Math.PI * t));
            if (ease >= 0f) {
                float stepped = (t < 0.02f) ? 0.0f : 1.0f;
                return smooth + (stepped - smooth) * ease;
            } else {
                float amt = -ease;
                float late = (float) Math.pow(t, 1.0 + amt * 7.0);
                return smooth + (late - smooth) * amt;
            }
        }

        @Override
        public void process(HostPatchContext ctx) {
            float freqAkso = paramAkso("freq", 0f) + (hasInlet("freq_cv") ? inAkso("freq_cv") : 0f);
            float baseHz = (freqAkso < -62.0f) ? 0.0f : HostDspMath.lfoPitchToFreq(freqAkso);
            float amp = HostDspMath.clamp(paramNorm("amp", 0.5f) + (hasInlet("amp_cv") ? inNorm("amp_cv") : 0f), 0f, 1f);
            float ease = HostDspMath.clamp(paramNorm("ease", 0f) + (hasInlet("ease_cv") ? inNorm("ease_cv") : 0f), -1f, 1f);
            float slant = HostDspMath.clamp(paramNorm("slant", 0f) + (hasInlet("slant_cv") ? inNorm("slant_cv") : 0f), -1f, 1f);
            float jitter = HostDspMath.clamp(paramNorm("jitter", 0f) + (hasInlet("jitter_cv") ? inNorm("jitter_cv") : 0f), 0f, 1f);
            float cyclic = HostDspMath.clamp(paramNorm("cyclic", 0f) + (hasInlet("cyclic_cv") ? inNorm("cyclic_cv") : 0f), 0f, 1f);

            boolean rst = hasInlet("reset") && inBool("reset");
            if (rst && !prevReset) {
                for (int c = 0; c < N_CH; c++) {
                    phase[c] = 0.0;
                    stepIdx[c] = 0;
                    startVal[c] = loopVals[c][0];
                    targetVal[c] = loopVals[c][1];
                }
            }
            prevReset = rst;

            for (int c = 0; c < N_CH; c++) {
                boolean rising = targetVal[c] >= startVal[c];
                float slantMul = (float) Math.pow(2.0, (rising ? slant : -slant) * 1.5);
                double inc = (baseHz / HostDspMath.KR) * stepMul[c] * slantMul;
                phase[c] += inc;
                if (phase[c] >= 1.0) {
                    phase[c] -= Math.floor(phase[c]);
                    startVal[c] = targetVal[c];
                    stepIdx[c] = (stepIdx[c] + 1) & (CYCLE_LEN - 1);
                    float fresh = rngs[c].nextFloat() * 2.0f - 1.0f;
                    float nextTarget = fresh * (1.0f - cyclic) + loopVals[c][stepIdx[c]] * cyclic;
                    loopVals[c][stepIdx[c]] = loopVals[c][stepIdx[c]] * cyclic + fresh * (1.0f - cyclic);
                    targetVal[c] = nextTarget;
                    float j = (rngs[c].nextFloat() * 2.0f - 1.0f) * jitter * 0.75f;
                    stepMul[c] = (float) Math.pow(2.0, j);
                }
                float u = shapeEase((float) phase[c], ease);
                float outVal = (startVal[c] + (targetVal[c] - startVal[c]) * u) * amp;
                if (c < outletCount()) {
                    setOutNorm(c, outVal);
                }
            }
        }
    }

    private static final class AdsrChanceNode extends HostNode {
        private static final int IDLE = 0, DELAY = 1, RISE = 2, HOLD = 3, FALL = 4;

        private int stage = IDLE;
        private float stagePhase = 0f;
        private float envVal = 0f;
        private int repeatsLeft = 0;
        private boolean prevTrig = false;
        private boolean prevFire = false;
        private final java.util.Random rng = new java.util.Random(0x51A3C7E9L);

        AdsrChanceNode(IAxoObjectInstance inst) {
            super(inst);
        }

        private static float applyEase(float t, float ease) {
            if (t <= 0f) return 0f;
            if (t >= 1f) return 1f;
            double p = Math.pow(2.5, -ease);
            return (float) Math.pow(t, p);
        }

        @Override
        public void process(HostPatchContext ctx) {
            float delayNorm = HostDspMath.clamp(paramNorm("delay", 0f) + (hasInlet("delay_cv") ? inNorm("delay_cv") : 0f), 0f, 1f);
            float timeNorm = HostDspMath.clamp(paramNorm("time", 0.25f) + (hasInlet("time_cv") ? inNorm("time_cv") : 0f), 0f, 1f);
            float holdNorm = HostDspMath.clamp(paramNorm("hold", 0f) + (hasInlet("hold_cv") ? inNorm("hold_cv") : 0f), 0f, 1f);
            float slant = HostDspMath.clamp(paramNorm("slant", 0f) + (hasInlet("slant_cv") ? inNorm("slant_cv") : 0f), -1f, 1f);
            float ease = HostDspMath.clamp(paramNorm("ease", 0f), -1f, 1f);
            float chance = HostDspMath.clamp(paramNorm("chance", 1f) + (hasInlet("chance_cv") ? inNorm("chance_cv") : 0f), 0f, 1f);
            int repeatCount = Math.max(0, paramInt("repeat", 0));
            boolean loopOn = paramBool("loop", false);

            boolean trig = hasInlet("trig") && inBool("trig");
            boolean fire = paramBool("fire", false);
            boolean trigRise = (trig && !prevTrig) || (fire && !prevFire);
            prevTrig = trig;
            prevFire = fire;

            float delaySec = delayNorm * delayNorm * 1.5f;
            float totalSec = 0.01f + timeNorm * timeNorm * 5.0f;
            float holdSec = holdNorm * holdNorm * 2.0f;
            float riseFrac = 0.5f + slant * 0.48f;
            float riseSec = Math.max(0.002f, totalSec * riseFrac);
            float fallSec = Math.max(0.002f, totalSec * (1.0f - riseFrac));

            boolean firedPulse = false;
            if (trigRise) {
                if (rng.nextFloat() <= chance) {
                    stage = (delaySec > 0.001f) ? DELAY : RISE;
                    stagePhase = 0f;
                    repeatsLeft = repeatCount;
                    firedPulse = true;
                }
            } else if (stage == IDLE && loopOn) {
                if (rng.nextFloat() <= chance) {
                    stage = (delaySec > 0.001f) ? DELAY : RISE;
                    stagePhase = 0f;
                    firedPulse = true;
                } else {
                    stage = DELAY;
                    stagePhase = 0f;
                    delaySec = (delaySec > 0.05f) ? delaySec : (totalSec * 0.5f);
                }
            }

            float kDt = 1.0f / HostDspMath.KR;
            switch (stage) {
                case DELAY:
                    envVal = 0f;
                    stagePhase += kDt / Math.max(0.001f, delaySec);
                    if (stagePhase >= 1.0f) {
                        stage = RISE;
                        stagePhase = 0f;
                    }
                    break;
                case RISE:
                    stagePhase += kDt / riseSec;
                    if (stagePhase >= 1.0f) {
                        envVal = 1.0f;
                        stagePhase = 0f;
                        stage = (holdSec > 0.001f) ? HOLD : FALL;
                    } else {
                        envVal = applyEase(stagePhase, ease);
                    }
                    break;
                case HOLD:
                    envVal = 1.0f;
                    stagePhase += kDt / Math.max(0.001f, holdSec);
                    if (stagePhase >= 1.0f) {
                        stage = FALL;
                        stagePhase = 0f;
                    }
                    break;
                case FALL:
                    stagePhase += kDt / fallSec;
                    if (stagePhase >= 1.0f) {
                        envVal = 0f;
                        stagePhase = 0f;
                        if (repeatsLeft > 0) {
                            repeatsLeft--;
                            stage = (delaySec > 0.001f) ? DELAY : RISE;
                            firedPulse = true;
                        } else if (loopOn) {
                            if (rng.nextFloat() <= chance) {
                                stage = (delaySec > 0.001f) ? DELAY : RISE;
                                firedPulse = true;
                            } else {
                                stage = IDLE;
                            }
                        } else {
                            stage = IDLE;
                        }
                    } else {
                        envVal = 1.0f - applyEase(stagePhase, -ease);
                    }
                    break;
                default:
                    envVal = 0f;
                    break;
            }

            setOutNorm(0, envVal);
            if (outletCount() > 1) {
                setOutBool(1, firedPulse);
            }
        }
    }
}
