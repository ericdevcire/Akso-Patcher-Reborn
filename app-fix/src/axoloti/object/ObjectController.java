package axoloti.object;

import axoloti.mvc.AbstractController;
import axoloti.mvc.IView;
import axoloti.object.attribute.AxoAttribute;
import axoloti.object.inlet.Inlet;
import axoloti.object.outlet.Outlet;
import axoloti.object.parameter.Parameter;

/**
 *
 * @author jtaelman
 */
public class ObjectController extends AbstractController<IAxoObject, IView> {

    ObjectController(IAxoObject model) {
        super(model);
    }

    public void addParameter(Parameter parameter) {
        // Akso fix: an on-parent parameter of a subpatch is added here by
        // ParameterInstance.setOnParent(). When a polymorphic object inside the
        // subpatch switches variant, the new instance adds its parameter but the
        // old instance's one is never removed, so the subpatch exposed the same
        // parameter twice (duplicate knob, "redeclaration of PARAM_INDEX_...").
        // Replace a stale parameter of the same name instead of adding a second.
        if (getModel() instanceof AxoObjectPatcher && parameter.getName() != null) {
            for (Parameter p : new java.util.ArrayList<>(((AxoObject) getModel()).getParameters())) {
                if (p != parameter && parameter.getName().equals(p.getName())) {
                    removeUndoableElementFromList(AxoObject.OBJ_PARAMETERS, p);
                }
            }
        }
        parameter.setParent((AxoObject) getModel());
        addUndoableElementToList(AxoObject.OBJ_PARAMETERS, parameter);
    }

    public void removeParameter(Parameter parameter) {
        removeUndoableElementFromList(AxoObject.OBJ_PARAMETERS, parameter);
    }

    public void addAttribute(AxoAttribute attribute) {
        attribute.setParent((AxoObject) getModel());
        addUndoableElementToList(AxoObject.OBJ_ATTRIBUTES, attribute);
    }

    public void removeAttribute(AxoAttribute parameter) {
        removeUndoableElementFromList(AxoObject.OBJ_ATTRIBUTES, parameter);
    }

    public void addInlet(Inlet inlet) {
        inlet.setParent((AxoObject) getModel());
        addUndoableElementToList(AxoObject.OBJ_INLETS, inlet);
    }

    public void removeInlet(Inlet inlet) {
        removeUndoableElementFromList(AxoObject.OBJ_INLETS, inlet);
    }

    public void addOutlet(Outlet outlet) {
        outlet.setParent((AxoObject) getModel());
        addUndoableElementToList(AxoObject.OBJ_OUTLETS, outlet);
    }

    public void removeOutlet(Outlet outlet) {
        removeUndoableElementFromList(AxoObject.OBJ_OUTLETS, outlet);
    }

}
