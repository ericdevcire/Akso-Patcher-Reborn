package axoloti.codegen.patch.object;

import axoloti.patch.object.AxoObjectInstance;
import axoloti.patch.object.AxoObjectInstanceComment;
import axoloti.patch.object.AxoObjectInstanceHyperlink;
import axoloti.patch.object.AxoObjectInstancePatcher;
import axoloti.patch.object.AxoObjectInstanceZombie;
import axoloti.patch.object.IAxoObjectInstance;

/**
 * Akso fix: same as the original factory, except that zombie instances
 * (objects whose definition could not be found) get the dummy codegen view,
 * like comments and hyperlinks. The original generated an unnamed C++ class
 * with untyped inlets/outlets for them, so any patch containing a zombie
 * failed to compile with unreadable gcc errors.
 */
public class AxoObjectInstanceCodegenViewFactory {

    private AxoObjectInstanceCodegenViewFactory() {
    }

    public static IAxoObjectInstanceCodegenView createView(IAxoObjectInstance o) {
        IAxoObjectInstanceCodegenView view;
        if (o instanceof AxoObjectInstancePatcher) {
            view = new AxoObjectInstancePatcherCodegenView((AxoObjectInstancePatcher) o);
        } else if (o instanceof AxoObjectInstanceZombie) {
            AxoObjectInstanceZombie z = (AxoObjectInstanceZombie) o;
            if (!z.getInletInstances().isEmpty() || !z.getOutletInstances().isEmpty()) {
                // A connected zombie would leave dangling nets: stop with a readable message.
                throw new IllegalStateException("Object not found: \"" + z.getTypeName()
                        + "\" (instance \"" + z.getInstanceName()
                        + "\"). Replace or delete it before compiling.");
            }
            view = new AxoObjectInstanceDummyCodegenView(o);
        } else if (o instanceof AxoObjectInstance) {
            view = new AxoObjectInstanceParentCodegenView(o);
        } else if (o instanceof AxoObjectInstanceComment) {
            view = new AxoObjectInstanceDummyCodegenView(o);
        } else if (o instanceof AxoObjectInstanceHyperlink) {
            view = new AxoObjectInstanceDummyCodegenView(o);
        } else {
            return null;
        }
        o.getController().addView(view);
        return view;
    }
}
