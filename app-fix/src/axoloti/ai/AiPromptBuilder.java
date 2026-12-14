package axoloti.ai;

import axoloti.object.IAxoObject;
import axoloti.object.inlet.Inlet;
import axoloti.object.outlet.Outlet;
import axoloti.object.parameter.Parameter;
import axoloti.objectlibrary.AxoObjects;
import axoloti.patch.PatchModel;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Builds structured system and user prompts for AI agents so they output valid
 * JSON plans directly executable by PatcherApi (both patches and custom .axo objects).
 */
public final class AiPromptBuilder {

    public enum Mode {
        CURRENT_PATCH,
        NEW_PATCH,
        CUSTOM_OBJECT
    }

    private static final List<String> CORE_OBJECT_IDS = Arrays.asList(
            "midi/in/keyb", "midi/in/keyb touch", "midi/in/cc",
            "audio/in stereo", "audio/out stereo", "audio/out left",
            "osc/sine", "osc/saw", "osc/tri", "osc/square", "osc/pwm",
            "osc/supersaw", "osc/brds/saw", "osc/osc_morph", "osc/osc_hybrid", "osc/osc_reson",
            "noise/white", "noise/pink",
            "filter/vcf3", "filter/lp m", "filter/hp m", "filter/bp m", "filter/vcf_character",
            "env/adsr", "env/ad", "env/d", "env/adsr_chance",
            "lfo/sine", "lfo/saw", "lfo/square", "lfo/lfo_morph", "lfo/drift_quad",
            "gain/vca", "mix/mix 2", "mix/mix 4", "mix/mix 2 g", "mix/mix 4 g",
            "math/*", "math/+", "math/gain", "math/*c", "math/glide",
            "ctrl/dial p", "ctrl/dial b", "ctrl/toggle", "ctrl/button", "ctrl/i",
            "delay/echo", "delay/echo fdbk", "delay/echo fdbk mix",
            "reverb/fdn4", "fx/chorus", "fx/flanger", "fx/granular", "fx/tape_heads", "fx/creative_looper",
            "dist/soft", "dist/hardclip", "dyn/comp", "spat/pan",
            "rand/uniform f trig", "timer/delayedpulse", "pulse/d m"
    );

    private AiPromptBuilder() {
    }

    public static String buildSystemPrompt(Mode mode, PatchModel currentPatch, String userPrompt) {
        StringBuilder sb = new StringBuilder();
        sb.append("You are an expert Akso / Axoloti modular synthesizer patch and DSP object designer.\n");
        sb.append("You control the Akso Patcher directly by returning a SINGLE JSON object.\n");
        sb.append("Respond ONLY with a valid JSON object (wrapped in ```json ... ``` or raw JSON). Do NOT include extra prose outside the JSON.\n\n");

        sb.append("JSON SCHEMA:\n");
        sb.append("{\n");
        sb.append("  \"explanation\": \"Short summary in the user's language of what was created\",\n");
        if (mode == Mode.NEW_PATCH) {
            sb.append("  \"mode\": \"new_patch\",\n");
        } else {
            sb.append("  \"mode\": \"current_patch\",\n");
        }
        sb.append("  \"clear\": false,\n");
        sb.append("  \"custom_objects\": [\n");
        sb.append("    {\n");
        sb.append("      \"id\": \"ai/my_dsp\",\n");
        sb.append("      \"category\": \"ai\",\n");
        sb.append("      \"description\": \"Short description\",\n");
        sb.append("      \"save_to_library\": true,\n");
        sb.append("      \"add_to_patch\": true,\n");
        sb.append("      \"inlets\": [{\"name\": \"in\", \"type\": \"frac32buffer\", \"description\": \"audio in\"}],\n");
        sb.append("      \"outlets\": [{\"name\": \"out\", \"type\": \"frac32buffer\", \"description\": \"audio out\"}],\n");
        sb.append("      \"params\": [{\"name\": \"amount\", \"type\": \"frac32.u.map\", \"description\": \"amount\"}],\n");
        sb.append("      \"code_declaration\": \"// C/C++ member vars & helpers\",\n");
        sb.append("      \"code_init\": \"// init code\",\n");
        sb.append("      \"code_krate\": \"// k-rate (3 kHz) code\",\n");
        sb.append("      \"code_srate\": \"// s-rate (48 kHz) code: outlet_out = inlet_in;\"\n");
        sb.append("    }\n");
        sb.append("  ],\n");
        sb.append("  \"objects\": [\n");
        sb.append("    {\"name\": \"keyb_1\", \"type\": \"midi/in/keyb\", \"x\": 28, \"y\": 28},\n");
        sb.append("    {\"name\": \"osc_1\", \"type\": \"osc/saw\", \"x\": 210, \"y\": 28, \"params\": {\"pitch\": 0.0}}\n");
        sb.append("  ],\n");
        sb.append("  \"connections\": [\n");
        sb.append("    {\"from\": \"keyb_1\", \"outlet\": \"note\", \"to\": \"osc_1\", \"inlet\": \"pitch\"}\n");
        sb.append("  ],\n");
        sb.append("  \"set_params\": [\n");
        sb.append("    {\"object\": \"osc_1\", \"param\": \"pitch\", \"value\": -12.0}\n");
        sb.append("  ],\n");
        sb.append("  \"delete_objects\": []\n");
        sb.append("}\n\n");

        sb.append("RULES:\n");
        sb.append("1. Use ONLY object IDs and exact inlet/outlet/param names from the AVAILABLE OBJECTS catalog below (or custom_objects you define in the same JSON).\n");
        sb.append("2. Signal flow left-to-right: place MIDI/triggers at x=28, oscillators/sources at x=210, filters/envelopes at x=420, VCAs/FX at x=630, audio/out stereo at x=840. Space rows vertically by ~182 px.\n");
        sb.append("3. Connect audio outputs (frac32buffer) ONLY to audio inputs, and k-rate/bool outputs ONLY to compatible inputs.\n");
        sb.append("4. Parameter values for frac32.u.map are 0.0..64.0, frac32.s.map are -64.0..64.0.\n");
        sb.append("5. For custom .axo C++ code (Akso STM32H7 Q27 fixed-point): 1.0 = (1<<27), audio inlets/outlets in srate are int32_t `inlet_<name>` / `outlet_<name>`, params are `param_<name>`, multiply with `___SMMUL(a,b)<<5`, saturate with `__SSAT(x, 28)`.\n");
        if (mode == Mode.CUSTOM_OBJECT) {
            sb.append("6. The user wants a CUSTOM .axo OBJECT. Populate `custom_objects` with complete, compilable Akso C++ DSP code and set `add_to_patch`: true.\n");
        } else if (mode == Mode.NEW_PATCH) {
            sb.append("6. Set \"mode\": \"new_patch\" and build a complete, playable patch (including audio/out stereo and midi/in/keyb or generative modulation).\n");
        } else {
            sb.append("6. Modify or extend the current patch cleanly (\"mode\": \"current_patch\"). Only set \"clear\": true if the user explicitly asks to replace/clear the patch.\n");
        }

        // Include current patch state when editing current patch
        if (mode == Mode.CURRENT_PATCH && currentPatch != null) {
            try {
                Map<String, Object> state = PatcherApi.inspectPatch(currentPatch);
                List<Object> objs = MiniJson.asList(state.get("objects"));
                if (objs != null && !objs.isEmpty()) {
                    sb.append("\nCURRENT PATCH STATE:\n");
                    sb.append(MiniJson.stringify(state)).append("\n");
                }
            } catch (Exception ignored) {
            }
        }

        // Include compact object catalog
        sb.append("\nAVAILABLE OBJECTS (id | in:[...] | out:[...] | params:[...]):\n");
        sb.append(buildCompactCatalog(userPrompt));
        return sb.toString();
    }

    public static String buildCompactCatalog(String userPrompt) {
        AxoObjects axo = AxoObjects.getAxoObjects();
        if (axo == null || axo.objectList == null) {
            return "(object library not loaded)\n";
        }

        Map<String, IAxoObject> selected = new LinkedHashMap<>();

        // 1. Always add core objects that exist in the installed library
        for (String id : CORE_OBJECT_IDS) {
            IAxoObject obj = PatcherApi.resolveObjectType(id);
            if (obj != null) {
                selected.put(obj.getId(), obj);
            }
        }

        // 2. Add keyword matches from user prompt
        if (userPrompt != null && !userPrompt.trim().isEmpty()) {
            String[] words = userPrompt.toLowerCase(Locale.ROOT).split("[^a-z0-9_/+\\-]+");
            List<String> keywords = new ArrayList<>();
            for (String w : words) {
                if (w.length() >= 3) {
                    keywords.add(w);
                }
            }
            int added = 0;
            for (IAxoObject obj : axo.objectList) {
                if (added >= 50 || selected.size() >= 115) {
                    break;
                }
                if (obj == null || obj.getId() == null || selected.containsKey(obj.getId())) {
                    continue;
                }
                String idLow = obj.getId().toLowerCase(Locale.ROOT);
                String descLow = obj.getDescription() != null ? obj.getDescription().toLowerCase(Locale.ROOT) : "";
                for (String kw : keywords) {
                    if (idLow.contains(kw) || descLow.contains(kw)) {
                        selected.put(obj.getId(), obj);
                        added++;
                        break;
                    }
                }
            }
        }

        StringBuilder sb = new StringBuilder();
        for (IAxoObject obj : selected.values()) {
            sb.append("- ").append(obj.getId());
            if (obj.getInlets() != null && !obj.getInlets().isEmpty()) {
                sb.append(" | in:[");
                for (int i = 0; i < obj.getInlets().size(); i++) {
                    if (i > 0) sb.append(',');
                    Inlet in = obj.getInlets().get(i);
                    sb.append(in.getName());
                }
                sb.append(']');
            }
            if (obj.getOutlets() != null && !obj.getOutlets().isEmpty()) {
                sb.append(" | out:[");
                for (int i = 0; i < obj.getOutlets().size(); i++) {
                    if (i > 0) sb.append(',');
                    Outlet out = obj.getOutlets().get(i);
                    sb.append(out.getName());
                }
                sb.append(']');
            }
            if (obj.getParameters() != null && !obj.getParameters().isEmpty()) {
                sb.append(" | params:[");
                for (int i = 0; i < obj.getParameters().size(); i++) {
                    if (i > 0) sb.append(',');
                    Parameter p = obj.getParameters().get(i);
                    sb.append(p.getName());
                }
                sb.append(']');
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}
