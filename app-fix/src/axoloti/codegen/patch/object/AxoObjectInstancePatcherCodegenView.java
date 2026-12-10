package axoloti.codegen.patch.object;

import axoloti.codegen.patch.PatchViewCodegen;
import axoloti.object.AxoObjectPatcher;
import axoloti.patch.PatchModel;
import axoloti.patch.SubPatchMode;
import axoloti.codegen.patch.object.parameter.ParameterInstanceView;
import axoloti.patch.object.AxoObjectInstancePatcher;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 *
 * @author jtaelman
 */
public class AxoObjectInstancePatcherCodegenView extends AxoObjectInstanceCodegenView {

    AxoObjectInstancePatcherCodegenView(AxoObjectInstancePatcher objectInstance) {
        super(objectInstance);
        AxoObjectPatcher ao = (AxoObjectPatcher) objectInstance.getDModel();
        PatchModel pm = objectInstance.getSubPatchModel();
        PatchViewCodegen pvcg = new PatchViewCodegen(pm);

        // from GenerateAxoObjNormal
        if (pm.getSubPatchMode() == SubPatchMode.no ||
                pm.getSubPatchMode() == SubPatchMode.normal) {
/*
            ao.sLocalData = pvcg.GenerateStructCodePlusPlusSub("attr_parent", true)
                    + "static const int polyIndex = 0;\n";
            ao.sLocalData += pvcg.GenerateParamInitCode3("");
            ao.sLocalData += pvcg.GeneratePresetCode3("");
            ao.sLocalData += pvcg.GenerateModulationCode3();
            ao.sLocalData = ao.sLocalData.replaceAll("attr_poly", "1");
            ao.sInitCode = pvcg.GenerateParamInitCodePlusPlusSub("attr_parent", "this");
            ao.sInitCode += pvcg.GenerateObjInitCodePlusPlusSub("attr_parent", "this");
            ao.sDisposeCode = pvcg.GenerateDisposeCodePlusPlusSub("attr_parent");
            ao.includes = pm.getIncludes();
            ao.depends = pm.getDepends();
            ao.modules = pm.getModules();
            ao.sKRateCode = "int i; \n";
            for (IAxoObjectInstance o : pm.objectinstances) {
                String typeName = o.getType().getId();
                if (typeName.equals("patch/inlet f") || typeName.equals("patch/inlet i") || typeName.equals("patch/inlet b")) {
                    ao.sKRateCode += "   " + o.getCInstanceName() + "_i._inlet = inlet_" + o.getLegalName() + ";\n";
                } else if (typeName.equals("patch/inlet string")) {
                    ao.sKRateCode += "   " + o.getCInstanceName() + "_i._inlet = (char *)inlet_" + o.getLegalName() + ";\n";
                } else if (typeName.equals("patch/inlet a")) {
                    ao.sKRateCode += "   for(i=0;i<BUFSIZE;i++) " + o.getCInstanceName() + "_i._inlet[i] = inlet_" + o.getLegalName() + "[i];\n";
                }
            }
            ao.sKRateCode += pvcg.GenerateDSPCodePlusPlusSub("attr_parent", true);
            for (IAxoObjectInstance o : pm.objectinstances) {
                String typeName = o.getType().getId();
                if (typeName.equals("patch/outlet f") || typeName.equals("patch/outlet i") || typeName.equals("patch/outlet b")) {
                    ao.sKRateCode += "   outlet_" + o.getLegalName() + " = " + o.getCInstanceName() + "_i._outlet;\n";
                } else if (typeName.equals("patch/outlet string")) {
                    ao.sKRateCode += "   outlet_" + o.getLegalName() + " = (char *)" + o.getCInstanceName() + "_i._outlet;\n";
                } else if (typeName.equals("patch/outlet a")) {
                    ao.sKRateCode += "      for(i=0;i<BUFSIZE;i++) outlet_" + o.getLegalName() + "[i] = " + o.getCInstanceName() + "_i._outlet[i];\n";
                }
            }

            ao.sMidiCode = ""
                    + "if ( attr_mididevice > 0 && dev > 0 && attr_mididevice != dev) return;\n"
                    + "if ( attr_midiport > 0 && port > 0 && attr_midiport != port) return;\n"
                    + pvcg.GenerateMidiInCodePlusPlus();
*/
            pvcg.generateNormalCode(ao);
        } else if (pm.getSubPatchMode() == SubPatchMode.polyphonic) {
            pvcg.generatePolyCode(ao);
        } else if (pm.getSubPatchMode() == SubPatchMode.polychannel) {
            pvcg.generatePolyChannelCode(ao);
        } else if (pm.getSubPatchMode() == SubPatchMode.polyexpression) {
            pvcg.generatePolyExpressionCode(ao);
        }
    }

    // Akso fix: give subpatch instances a pointer to their parent patch, so that
    // object references like "../table" (generated as parent->parent->...) compile.
    @Override
    public String generateInstanceCodePlusPlus(String classname, boolean enableOnParent) {
        String s = "  public: " + classname + " * parent;\n"
                + super.generateInstanceCodePlusPlus(classname, enableOnParent);
        // polyphonic subpatches: objects live in "voice", give it the same parent pointer
        String common = "\n" + getDModel().getCInstanceName() + " *common;\n";
        int c = s.indexOf(common);
        if (c >= 0) {
            int e = c + common.length();
            s = s.substring(0, e) + classname + " * parent;\n" + s.substring(e);
        }
        return s;
    }

    @Override
    public String generateInitCodePlusPlus(String classname, boolean enableOnParent) {
        String s = super.generateInitCodePlusPlus(classname, enableOnParent);
        int i = s.indexOf(") {\n");
        if (i < 0) {
            return s;
        }
        s = s.substring(0, i + 4) + "this->parent = parent;\n" + s.substring(i + 4);
        int c = s.indexOf("v->common = this;");
        if (c >= 0) {
            int e = c + "v->common = this;".length();
            s = s.substring(0, e) + " v->parent = this->parent;" + s.substring(e);
        }
        return s;
    }


    /**
     * Akso fix: when a polymorphic object inside the subpatch switches variant
     * (because of what is connected to its inlets), its on-parent parameter is
     * registered twice on the subpatch instance. Both copies have the same name,
     * so the generated PARAM_INDEX_... constant was declared twice and the
     * patch failed to compile ("redeclaration of PARAM_INDEX_..."). Keep the
     * first parameter of each name; code referring to the other one uses the
     * same name, hence the same index.
     */
    @Override
    public List<ParameterInstanceView> getParameterInstanceViews() {
        List<ParameterInstanceView> all = super.getParameterInstanceViews();
        Set<String> seen = new HashSet<>();
        List<ParameterInstanceView> unique = new ArrayList<>(all.size());
        for (ParameterInstanceView v : all) {
            if (seen.add(v.getDModel().getName())) {
                unique.add(v);
            }
        }
        return unique.size() == all.size() ? all : unique;
    }
}
