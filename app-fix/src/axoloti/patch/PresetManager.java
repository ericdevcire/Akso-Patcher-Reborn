package axoloti.patch;

import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.parameter.ParameterInstance;
import axoloti.patch.object.parameter.preset.Preset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Akso fix: whole-patch presets.
 *
 * A preset is a snapshot of every parameter of the patch (top level, which
 * includes the parameters a subpatch shows on its parent). Preset k is stored
 * as entry k of each parameter's preset list, the storage the firmware preset
 * table is generated from, so MIDI (aksofix/pgm preset) recalls the same
 * presets as the editor. Names and favourites live in the patch's PresetBank.
 * Every change goes through the undo manager.
 */
public class PresetManager {

    private static final Logger LOG = Logger.getLogger(PresetManager.class.getName());

    /** Above this size the preset table may not fit next to the patch in SRAM3. */
    private static final int TABLE_WARN_BYTES = 40 * 1024;

    private final PatchModel patch;

    public PresetManager(PatchModel patch) {
        this.patch = patch;
    }

    // ---------------------------------------------------------------- reading

    public List<ParameterInstance> getParameters() {
        List<ParameterInstance> r = new ArrayList<>();
        for (IAxoObjectInstance o : patch.getObjectInstances()) {
            List<ParameterInstance> ps = o.getParameterInstances();
            if (ps != null) {
                r.addAll(ps);
            }
        }
        return r;
    }

    private static List<Preset> presetsOf(ParameterInstance p) {
        List<Preset> l = p.getPresets();
        return l == null ? Collections.<Preset>emptyList() : l;
    }

    private int highestStoredIndex() {
        int max = 0;
        for (ParameterInstance p : getParameters()) {
            for (Preset pr : presetsOf(p)) {
                max = Math.max(max, pr.getIndex());
            }
        }
        return max;
    }

    /**
     * The bank: the stored one, or for a patch made with the old preset
     * system, one entry per preset index found in its parameters.
     */
    public PresetBank getBank() {
        PresetBank b = patch.getPresetBank();
        if (b != null) {
            return b;
        }
        b = new PresetBank();
        int n = highestStoredIndex();
        for (int i = 1; i <= n; i++) {
            b.entries.add(new PresetBank.Entry("Preset " + i, false));
        }
        return b;
    }

    public int size() {
        return getBank().size();
    }

    public String getName(int i) {
        return getBank().get(i).getName();
    }

    public boolean isFavourite(int i) {
        return getBank().get(i).isFavourite();
    }

    /**
     * The preset whose stored values equal the current value of every
     * parameter it holds (preferred first), or 0.
     */
    public int findMatching(int preferred) {
        int n = size();
        List<ParameterInstance> ps = getParameters();
        if (preferred >= 1 && preferred <= n && matches(ps, preferred)) {
            return preferred;
        }
        for (int i = 1; i <= n; i++) {
            if (matches(ps, i)) {
                return i;
            }
        }
        return 0;
    }

    private static boolean matches(List<ParameterInstance> ps, int i) {
        boolean any = false;
        for (ParameterInstance p : ps) {
            Preset pr = p.getPreset(i);
            if (pr != null) {
                Object v = pr.getValue();
                if (v == null || !v.equals(p.getValue())) {
                    return false;
                }
                any = true;
            }
        }
        return any;
    }

    /** A name that no preset uses yet, built from base. */
    public String uniqueName(String base) {
        PresetBank b = getBank();
        String name = base;
        int n = 2;
        while (true) {
            boolean used = false;
            for (PresetBank.Entry e : b.entries) {
                if (e.getName().equals(name)) {
                    used = true;
                    break;
                }
            }
            if (!used) {
                return name;
            }
            name = base + " " + n++;
        }
    }

    // ---------------------------------------------------------------- writing

    private void undoGroup(String name) {
        patch.getController().addMetaUndo(name);
        migrate();
    }

    /**
     * A patch from the old preset system has presets holding only some
     * parameters: complete them with the current value of the others, so
     * that every preset sets the whole patch. Done once, with the first change.
     */
    private void migrate() {
        if (patch.getPresetBank() != null) {
            return;
        }
        int n = highestStoredIndex();
        if (n == 0) {
            return;
        }
        boolean any = false;
        for (ParameterInstance p : getParameters()) {
            List<Preset> l = new ArrayList<>(presetsOf(p));
            boolean changed = false;
            for (int i = 1; i <= n; i++) {
                if (p.getPreset(i) == null) {
                    l.add(p.presetFactory(i, p.getValue()));
                    changed = true;
                }
            }
            if (changed) {
                setPresets(p, l);
                any = true;
            }
        }
        if (any) LOG.log(Level.INFO, "Presets: the {0} presets made with the old preset system now hold all the controls of the patch.", n);
    }

    private static void setPresets(ParameterInstance p, List<Preset> l) {
        Collections.sort(l, new Comparator<Preset>() {
            @Override
            public int compare(Preset a, Preset b) {
                return Integer.compare(a.getIndex(), b.getIndex());
            }
        });
        p.getController().generic_setModelUndoableProperty(ParameterInstance.PRESETS, l);
    }

    private void setBank(PresetBank b) {
        patch.getController().generic_setModelUndoableProperty(PatchModel.PATCH_PRESETBANK, b);
        syncSettings(b.size());
    }

    /** Keep the firmware preset table (patch settings) large enough for the bank. */
    private void syncSettings(int npresets) {
        int np = Math.max(1, npresets);
        int ne = Math.max(1, getParameters().size());
        if (patch.getNPresets() != np) {
            patch.getController().generic_setModelUndoableProperty(PatchModel.PATCH_NPRESETS, np);
        }
        if (patch.getNPresetEntries() < ne) {
            patch.getController().generic_setModelUndoableProperty(PatchModel.PATCH_NPRESETENTRIES, ne);
        }
        int bytes = patch.getNPresets() * patch.getNPresetEntries() * 8;
        if (bytes > TABLE_WARN_BYTES) {
            LOG.log(Level.WARNING, "Presets: the preset table takes {0} bytes ({1} presets x {2} controls); "
                    + "if the patch no longer fits in memory, delete some presets.",
                    new Object[]{bytes, patch.getNPresets(), patch.getNPresetEntries()});
        }
    }

    /** Store the current value of every parameter as preset i. */
    private void storeState(int i) {
        for (ParameterInstance p : getParameters()) {
            List<Preset> l = new ArrayList<>();
            for (Preset pr : presetsOf(p)) {
                if (pr.getIndex() != i) {
                    l.add(pr);
                }
            }
            l.add(p.presetFactory(i, p.getValue()));
            setPresets(p, l);
        }
    }

    /** Renumber the presets of every parameter: index -> map[index] (0 drops it). */
    private void renumber(int[] map) {
        for (ParameterInstance p : getParameters()) {
            List<Preset> old = presetsOf(p);
            if (old.isEmpty()) {
                continue;
            }
            List<Preset> l = new ArrayList<>();
            boolean changed = false;
            for (Preset pr : old) {
                int idx = pr.getIndex();
                int to = (idx >= 0 && idx < map.length) ? map[idx] : idx;
                if (to == idx) {
                    l.add(pr);
                } else {
                    changed = true;
                    if (to > 0) {
                        l.add(p.presetFactory(to, pr.getValue()));
                    }
                }
            }
            if (changed) {
                setPresets(p, l);
            }
        }
    }

    /** Apply preset i to the patch (and to the board when live). */
    public void recall(int i) {
        patch.getController().addMetaUndo("recall preset " + getName(i));
        for (ParameterInstance p : getParameters()) {
            Preset pr = p.getPreset(i);
            if (pr != null) {
                Object v = pr.getValue();
                if (v != null && !v.equals(p.getValue())) {
                    p.getController().changeValue(v);
                }
            }
        }
    }

    /** New preset from the current state, at the end. @return its number */
    public int add(String name) {
        PresetBank b = getBank().copy();
        b.entries.add(new PresetBank.Entry(name, false));
        int i = b.size();
        undoGroup("add preset " + name);
        storeState(i);
        setBank(b);
        return i;
    }

    /** Overwrite preset i with the current state. */
    public void save(int i) {
        undoGroup("save preset " + getName(i));
        storeState(i);
        if (patch.getPresetBank() == null) {
            setBank(getBank().copy());
        } else {
            syncSettings(size());
        }
    }

    public void rename(int i, String name) {
        PresetBank b = getBank().copy();
        b.entries.set(i - 1, new PresetBank.Entry(name, b.get(i).isFavourite()));
        undoGroup("rename preset");
        setBank(b);
    }

    public void setFavourite(int i, boolean fav) {
        PresetBank b = getBank().copy();
        b.entries.set(i - 1, new PresetBank.Entry(b.get(i).getName(), fav));
        undoGroup(fav ? "add to favourites" : "remove from favourites");
        setBank(b);
    }

    /** Copy preset i to i+1, shifting the following ones. @return the copy's number */
    public int duplicate(int i) {
        PresetBank b = getBank().copy();
        PresetBank.Entry e = b.get(i);
        int n = b.size();
        b.entries.add(i, new PresetBank.Entry(uniqueName(e.getName() + " copy"), e.isFavourite()));
        undoGroup("duplicate preset " + e.getName());
        int[] map = identity(n + 1);
        for (int k = i + 1; k <= n; k++) {
            map[k] = k + 1;
        }
        renumber(map);
        for (ParameterInstance p : getParameters()) {
            Preset pr = p.getPreset(i);
            if (pr != null) {
                List<Preset> l = new ArrayList<>(presetsOf(p));
                l.add(p.presetFactory(i + 1, pr.getValue()));
                setPresets(p, l);
            }
        }
        setBank(b);
        return i + 1;
    }

    public void delete(int i) {
        PresetBank b = getBank().copy();
        int n = b.size();
        String name = b.get(i).getName();
        b.entries.remove(i - 1);
        undoGroup("delete preset " + name);
        int[] map = identity(Math.max(n, highestStoredIndex()) + 1);
        map[i] = 0;
        for (int k = i + 1; k < map.length; k++) {
            map[k] = k - 1;
        }
        renumber(map);
        setBank(b);
    }

    /** Swap presets i and j (changes their MIDI numbers). */
    public void swap(int i, int j) {
        PresetBank b = getBank().copy();
        PresetBank.Entry ei = b.get(i);
        b.entries.set(i - 1, b.get(j));
        b.entries.set(j - 1, ei);
        undoGroup("move preset " + ei.getName());
        int[] map = identity(Math.max(Math.max(i, j), highestStoredIndex()) + 1);
        map[i] = j;
        map[j] = i;
        renumber(map);
        setBank(b);
    }

    private static int[] identity(int n) {
        int[] m = new int[n];
        for (int k = 0; k < n; k++) {
            m[k] = k;
        }
        return m;
    }
}
