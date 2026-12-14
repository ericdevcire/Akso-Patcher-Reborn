package axoloti.live.host;

import axoloti.patch.object.parameter.ParameterInstance;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Lock-free bridge between host-side AutomationMicroGraph and the DSP engine.
 * Keeps target UI knobs stationary (under full user control) while feeding
 * the modulated parameter value directly to HostNode DSP in real time.
 */
public final class AutomationModulator {

    private static final ConcurrentHashMap<ParameterInstance<?, ?>, Double> MODULATED = new ConcurrentHashMap<>();

    private AutomationModulator() {
    }

    public static void setModulatedAkso(ParameterInstance<?, ?> param, double aksoValue) {
        if (param != null) {
            MODULATED.put(param, aksoValue);
        }
    }

    public static void clear(ParameterInstance<?, ?> param) {
        if (param != null) {
            MODULATED.remove(param);
        }
    }

    public static Double getModulatedAkso(ParameterInstance<?, ?> param) {
        return (param != null) ? MODULATED.get(param) : null;
    }
}
