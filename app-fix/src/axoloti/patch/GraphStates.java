package axoloti.patch;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import org.simpleframework.xml.Attribute;
import org.simpleframework.xml.ElementList;
import org.simpleframework.xml.Root;

/**
 * Akso Patcher Reborn: persists the expanded/collapsed state of host-side
 * node UI micro-graphs inside the .axp patch file (host UI metadata only,
 * 0% Core RAM/CPU impact).
 */
@Root(name = "graphstates")
public class GraphStates {

    @ElementList(inline = true, entry = "node", required = false)
    List<Entry> entries = new ArrayList<>();

    @Root(name = "node")
    public static class Entry {

        @Attribute(required = false)
        String name;

        @Attribute(required = false)
        boolean expanded;

        public Entry() {
        }

        public Entry(String name, boolean expanded) {
            this.name = name;
            this.expanded = expanded;
        }
    }

    public GraphStates() {
    }

    public Boolean getExpanded(String instanceName) {
        if (instanceName == null || entries == null) {
            return null;
        }
        for (Entry e : entries) {
            if (instanceName.equals(e.name)) {
                return Boolean.valueOf(e.expanded);
            }
        }
        return null;
    }

    public void setExpanded(String instanceName, boolean expanded) {
        if (instanceName == null || instanceName.isEmpty()) {
            return;
        }
        if (entries == null) {
            entries = new ArrayList<>();
        }
        for (Entry e : entries) {
            if (instanceName.equals(e.name)) {
                e.expanded = expanded;
                return;
            }
        }
        entries.add(new Entry(instanceName, expanded));
    }

    public void rename(String oldName, String newName) {
        if (oldName == null || newName == null || oldName.equals(newName) || entries == null) {
            return;
        }
        for (Entry e : entries) {
            if (oldName.equals(e.name)) {
                e.name = newName;
                return;
            }
        }
    }

    public void prune(Set<String> validNames) {
        if (entries == null) {
            return;
        }
        Iterator<Entry> it = entries.iterator();
        while (it.hasNext()) {
            Entry e = it.next();
            if (e == null || e.name == null || !validNames.contains(e.name)) {
                it.remove();
            }
        }
    }

    public boolean isEmpty() {
        return entries == null || entries.isEmpty();
    }
}
