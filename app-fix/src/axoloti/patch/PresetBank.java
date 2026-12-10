package axoloti.patch;

import java.util.ArrayList;
import java.util.List;
import org.simpleframework.xml.Attribute;
import org.simpleframework.xml.ElementList;
import org.simpleframework.xml.Root;

/**
 * Akso fix: names and favourites of the presets of a patch.
 *
 * Entry k (counted from 1) describes preset k, the preset that MIDI and
 * ApplyPreset(k) recall. The values themselves stay where Axoloti keeps them:
 * in the &lt;presets&gt; list of each parameter, so the firmware preset table
 * and older files keep working. Instances are treated as immutable: every
 * change makes a copy, so that undo can restore the previous bank.
 */
@Root(name = "presetbank")
public class PresetBank {

    @ElementList(inline = true, entry = "preset", required = false)
    List<Entry> entries = new ArrayList<>();

    @Root(name = "preset")
    public static class Entry {

        @Attribute(required = false)
        String name;
        @Attribute(required = false)
        Boolean fav;

        public Entry() {
        }

        public Entry(String name, boolean fav) {
            this.name = name;
            this.fav = fav ? Boolean.TRUE : null;
        }

        public String getName() {
            return name == null ? "" : name;
        }

        public boolean isFavourite() {
            return fav != null && fav;
        }
    }

    public PresetBank() {
    }

    public PresetBank copy() {
        PresetBank b = new PresetBank();
        for (Entry e : entries) {
            b.entries.add(new Entry(e.getName(), e.isFavourite()));
        }
        return b;
    }

    public int size() {
        return entries.size();
    }

    /** @param i preset number, from 1 */
    public Entry get(int i) {
        return entries.get(i - 1);
    }

    public List<Entry> getEntries() {
        return entries;
    }

    @Override
    public String toString() {
        return "PresetBank(" + entries.size() + ")";
    }
}
