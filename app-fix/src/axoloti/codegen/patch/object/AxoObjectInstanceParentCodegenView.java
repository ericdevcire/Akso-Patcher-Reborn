package axoloti.codegen.patch.object;

import axoloti.patch.object.IAxoObjectInstance;
import java.util.regex.Pattern;

/**
 * Akso fix: gives every object instance a "parent" member pointing to the
 * enclosing patch class, set at the start of Init().
 *
 * In Akso, "parent" only exists as a parameter of Init()/dsp(), so object
 * code that uses it from its own member functions (scripts writing
 * parent->PExch[...], preset managers, thread functions...) failed with
 * "'parent' was not declared in this scope". Inside Init()/dsp() the
 * parameter shadows the member and has the same value, so nothing changes
 * for existing code.
 */
class AxoObjectInstanceParentCodegenView extends AxoObjectInstanceCodegenView {

    // An object that already declares its own "parent" member is left alone.
    private static final Pattern OWN_PARENT = Pattern.compile("[\\w>]\\s*\\*\\s*parent\\s*;");

    AxoObjectInstanceParentCodegenView(IAxoObjectInstance o) {
        super(o);
    }

    private boolean declaresParent(String code) {
        return OWN_PARENT.matcher(code).find();
    }

    @Override
    public String generateInstanceCodePlusPlus(String classname, boolean enableOnParent) {
        String s = super.generateInstanceCodePlusPlus(classname, enableOnParent);
        if (declaresParent(s)) {
            return s;
        }
        return "  public: " + classname + " * parent;\n" + s;
    }

    @Override
    public String generateInitCodePlusPlus(String classname, boolean enableOnParent) {
        String s = super.generateInitCodePlusPlus(classname, enableOnParent);
        String decl = super.generateInstanceCodePlusPlus(classname, enableOnParent);
        if (declaresParent(decl)) {
            return s;
        }
        int init = s.indexOf("void Init(");
        if (init < 0) {
            return s;
        }
        int body = s.indexOf(") {\n", init);
        if (body < 0) {
            return s;
        }
        return s.substring(0, body + 4) + "this->parent = parent;\n" + s.substring(body + 4);
    }
}
