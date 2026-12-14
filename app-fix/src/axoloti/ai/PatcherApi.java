package axoloti.ai;

import axoloti.Axoloti;
import axoloti.abstractui.DocumentWindow;
import axoloti.abstractui.DocumentWindowList;
import axoloti.live.host.HostLiveSession;
import axoloti.mvc.AbstractDocumentRoot;
import axoloti.object.AxoObject;
import axoloti.object.AxoObjectAbstract;
import axoloti.object.AxoObjectFile;
import axoloti.object.IAxoObject;
import axoloti.object.attribute.AxoAttribute;
import axoloti.object.inlet.Inlet;
import axoloti.object.outlet.Outlet;
import axoloti.object.parameter.Parameter;
import axoloti.objectlibrary.AxoObjectTreeNode;
import axoloti.objectlibrary.AxoObjects;
import axoloti.patch.PatchController;
import axoloti.patch.PatchModel;
import axoloti.patch.net.Net;
import axoloti.patch.object.IAxoObjectInstance;
import axoloti.patch.object.attribute.AttributeInstance;
import axoloti.patch.object.attribute.AttributeInstanceInt;
import axoloti.patch.object.inlet.InletInstance;
import axoloti.patch.object.outlet.OutletInstance;
import axoloti.patch.object.parameter.ParameterInstance;
import axoloti.patch.object.parameter.ParameterInstanceBin;
import axoloti.patch.object.parameter.ParameterInstanceFrac32;
import axoloti.patch.object.parameter.ParameterInstanceInt32;
import axoloti.swingui.patch.PatchFrame;
import java.awt.Point;
import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.SwingUtilities;
import org.simpleframework.xml.Serializer;
import org.simpleframework.xml.core.Persister;

/**
 * Programmatic API for inspecting and mutating Akso patches and creating custom
 * .axo objects directly inside the running Patcher.
 *
 * All Swing/MVC operations are safely marshalled onto the Swing EDT.
 */
public final class PatcherApi {

    private PatcherApi() {
    }

    // ---- EDT marshalling ----

    public static <T> T runOnEdt(final Callable<T> task) throws Exception {
        if (SwingUtilities.isEventDispatchThread()) {
            return task.call();
        }
        final AtomicReference<T> result = new AtomicReference<>();
        final AtomicReference<Throwable> error = new AtomicReference<>();
        SwingUtilities.invokeAndWait(() -> {
            try {
                result.set(task.call());
            } catch (Throwable t) {
                error.set(t);
            }
        });
        if (error.get() != null) {
            Throwable t = error.get();
            if (t instanceof Exception) {
                throw (Exception) t;
            }
            throw new RuntimeException(t);
        }
        return result.get();
    }

    // ---- Open patch discovery & creation ----

    public static List<PatchFrame> getOpenPatchFrames() {
        List<PatchFrame> out = new ArrayList<>();
        try {
            List<DocumentWindow> wins = DocumentWindowList.getList();
            if (wins != null) {
                for (DocumentWindow dw : wins) {
                    if (dw instanceof PatchFrame) {
                        out.add((PatchFrame) dw);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return out;
    }

    public static PatchFrame getActivePatchFrame() {
        List<PatchFrame> frames = getOpenPatchFrames();
        for (PatchFrame pf : frames) {
            if (pf.isActive() || pf.isFocused()) {
                return pf;
            }
        }
        for (int i = frames.size() - 1; i >= 0; i--) {
            if (frames.get(i).isVisible()) {
                return frames.get(i);
            }
        }
        return frames.isEmpty() ? null : frames.get(frames.size() - 1);
    }

    public static PatchModel getPatchByIndex(int index) {
        List<PatchFrame> frames = getOpenPatchFrames();
        if (index >= 0 && index < frames.size()) {
            return frames.get(index).getDModel();
        }
        PatchFrame active = getActivePatchFrame();
        return active != null ? active.getDModel() : null;
    }

    public static List<Map<String, Object>> listOpenPatches() throws Exception {
        return runOnEdt(() -> {
            List<Map<String, Object>> list = new ArrayList<>();
            List<PatchFrame> frames = getOpenPatchFrames();
            for (int i = 0; i < frames.size(); i++) {
                PatchFrame pf = frames.get(i);
                PatchModel pm = pf.getDModel();
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("index", Integer.valueOf(i));
                m.put("title", pf.getTitle());
                m.put("file", pf.getFile() != null ? pf.getFile().getAbsolutePath() : "");
                m.put("active", Boolean.valueOf(pf.isActive() || pf.isFocused()));
                if (pm != null) {
                    m.put("object_count", Integer.valueOf(pm.getObjectInstances() != null ? pm.getObjectInstances().size() : 0));
                    m.put("net_count", Integer.valueOf(pm.getNets() != null ? pm.getNets().size() : 0));
                    m.put("live_host", Boolean.valueOf(HostLiveSession.isActiveFor(pm)));
                    m.put("locked", Boolean.valueOf(Boolean.TRUE.equals(pm.getLocked())));
                }
                list.add(m);
            }
            return list;
        });
    }

    public static PatchFrame createNewPatchFrame() throws Exception {
        return runOnEdt(() -> {
            PatchModel pm = new PatchModel();
            AbstractDocumentRoot docRoot = new AbstractDocumentRoot();
            pm.setDocumentRoot(docRoot);
            PatchController ctrl = pm.getController();
            PatchFrame pf = new PatchFrame(pm);
            ctrl.addView(pf);
            pf.setVisible(true);
            pf.toFront();
            return pf;
        });
    }

    public static Map<String, Object> inspectPatch(final PatchModel pm) throws Exception {
        return runOnEdt(() -> {
            Map<String, Object> out = new LinkedHashMap<>();
            if (pm == null) {
                out.put("error", "No active patch");
                return out;
            }
            out.put("file", pm.getFileNamePath() != null ? pm.getFileNamePath() : "");
            out.put("live_host", Boolean.valueOf(HostLiveSession.isActiveFor(pm)));
            out.put("locked", Boolean.valueOf(Boolean.TRUE.equals(pm.getLocked())));

            List<Map<String, Object>> objs = new ArrayList<>();
            if (pm.getObjectInstances() != null) {
                for (IAxoObjectInstance oi : pm.getObjectInstances()) {
                    objs.add(describeObjectInstance(oi));
                }
            }
            out.put("objects", objs);

            List<Map<String, Object>> conns = new ArrayList<>();
            if (pm.getNets() != null) {
                for (Net net : pm.getNets()) {
                    List<OutletInstance> srcs = net.getSources();
                    List<InletInstance> dsts = net.getDestinations();
                    if (srcs != null && !srcs.isEmpty() && dsts != null) {
                        OutletInstance src = srcs.get(0);
                        String srcObj = src.getParent() != null ? src.getParent().getInstanceName() : "";
                        for (InletInstance dst : dsts) {
                            String dstObj = dst.getParent() != null ? dst.getParent().getInstanceName() : "";
                            Map<String, Object> c = new LinkedHashMap<>();
                            c.put("from", srcObj);
                            c.put("outlet", src.getName());
                            c.put("to", dstObj);
                            c.put("inlet", dst.getName());
                            conns.add(c);
                        }
                    }
                }
            }
            out.put("connections", conns);
            return out;
        });
    }

    private static Map<String, Object> describeObjectInstance(IAxoObjectInstance oi) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", oi.getInstanceName());
        m.put("type", oi.getTypeName());
        m.put("x", Integer.valueOf(oi.getX()));
        m.put("y", Integer.valueOf(oi.getY()));

        Map<String, Object> params = new LinkedHashMap<>();
        if (oi.getParameterInstances() != null) {
            for (ParameterInstance pi : oi.getParameterInstances()) {
                params.put(pi.getName(), pi.getValue());
            }
        }
        if (!params.isEmpty()) {
            m.put("params", params);
        }

        Map<String, Object> attribs = new LinkedHashMap<>();
        if (oi.getAttributeInstances() != null) {
            for (AttributeInstance ai : oi.getAttributeInstances()) {
                attribs.put(ai.getName(), ai.getValue());
            }
        }
        if (!attribs.isEmpty()) {
            m.put("attribs", attribs);
        }

        List<String> inlets = new ArrayList<>();
        if (oi.getInletInstances() != null) {
            for (InletInstance ii : oi.getInletInstances()) {
                inlets.add(ii.getName());
            }
        }
        m.put("inlets", inlets);

        List<String> outlets = new ArrayList<>();
        if (oi.getOutletInstances() != null) {
            for (OutletInstance outI : oi.getOutletInstances()) {
                outlets.add(outI.getName());
            }
        }
        m.put("outlets", outlets);
        return m;
    }

    // ---- Object library search & lookup ----

    public static List<Map<String, Object>> searchObjects(String query, int limit) {
        AxoObjects axo = AxoObjects.getAxoObjects();
        if (axo == null || axo.objectList == null) {
            return Collections.emptyList();
        }
        String q = query != null ? query.trim().toLowerCase(Locale.ROOT) : "";
        String[] tokens = q.isEmpty() ? new String[0] : q.split("\\s+");

        List<ScoredObj> scored = new ArrayList<>();
        for (IAxoObject obj : axo.objectList) {
            if (obj == null || obj.getId() == null) {
                continue;
            }
            String idLower = obj.getId().toLowerCase(Locale.ROOT);
            String descLower = obj.getDescription() != null ? obj.getDescription().toLowerCase(Locale.ROOT) : "";
            int score = 0;
            if (tokens.length == 0) {
                score = 1;
            } else if (idLower.equals(q)) {
                score = 1000;
            } else if (idLower.startsWith(q)) {
                score = 500;
            } else {
                boolean allMatch = true;
                for (String tok : tokens) {
                    if (idLower.contains(tok)) {
                        score += 100;
                    } else if (descLower.contains(tok)) {
                        score += 20;
                    } else {
                        allMatch = false;
                        break;
                    }
                }
                if (!allMatch) {
                    continue;
                }
            }
            scored.add(new ScoredObj(obj, score));
        }

        Collections.sort(scored, new Comparator<ScoredObj>() {
            @Override
            public int compare(ScoredObj a, ScoredObj b) {
                int c = Integer.compare(b.score, a.score);
                if (c != 0) {
                    return c;
                }
                return a.obj.getId().compareTo(b.obj.getId());
            }
        });

        int max = limit > 0 ? Math.min(limit, scored.size()) : Math.min(40, scored.size());
        List<Map<String, Object>> res = new ArrayList<>(max);
        for (int i = 0; i < max; i++) {
            res.add(describeAxoObject(scored.get(i).obj, false));
        }
        return res;
    }

    public static Map<String, Object> getObjectInfo(String objectId) {
        IAxoObject obj = resolveObjectType(objectId);
        if (obj == null) {
            return null;
        }
        return describeAxoObject(obj, true);
    }

    public static IAxoObject resolveObjectType(String typeId) {
        if (typeId == null || typeId.trim().isEmpty()) {
            return null;
        }
        String key = typeId.trim();
        AxoObjects axo = AxoObjects.getAxoObjects();
        if (axo == null) {
            return null;
        }
        List<IAxoObject> exact = axo.getAxoObjectFromName(key, null);
        if (exact != null && !exact.isEmpty()) {
            return exact.get(0);
        }
        if (axo.objectList != null) {
            String low = key.toLowerCase(Locale.ROOT);
            for (IAxoObject o : axo.objectList) {
                if (o != null && o.getId() != null && o.getId().equalsIgnoreCase(low)) {
                    return o;
                }
            }
        }
        return null;
    }

    public static Map<String, Object> describeAxoObject(IAxoObject obj, boolean detailed) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("id", obj.getId());
        if (obj.getDescription() != null && !obj.getDescription().isEmpty()) {
            String d = obj.getDescription().replace('\n', ' ').trim();
            if (!detailed && d.length() > 140) {
                d = d.substring(0, 140) + "...";
            }
            m.put("description", d);
        }
        List<Object> inlets = new ArrayList<>();
        if (obj.getInlets() != null) {
            for (Inlet in : obj.getInlets()) {
                if (detailed) {
                    inlets.add(MiniJson.obj("name", in.getName(), "type", in.getClass().getSimpleName()));
                } else {
                    inlets.add(in.getName());
                }
            }
        }
        m.put("inlets", inlets);

        List<Object> outlets = new ArrayList<>();
        if (obj.getOutlets() != null) {
            for (Outlet out : obj.getOutlets()) {
                if (detailed) {
                    outlets.add(MiniJson.obj("name", out.getName(), "type", out.getClass().getSimpleName()));
                } else {
                    outlets.add(out.getName());
                }
            }
        }
        m.put("outlets", outlets);

        List<Object> params = new ArrayList<>();
        if (obj.getParameters() != null) {
            for (Parameter p : obj.getParameters()) {
                if (detailed) {
                    params.add(MiniJson.obj("name", p.getName(), "type", p.getClass().getSimpleName()));
                } else {
                    params.add(p.getName());
                }
            }
        }
        if (!params.isEmpty()) {
            m.put("params", params);
        }

        List<Object> attribs = new ArrayList<>();
        if (obj.getAttributes() != null) {
            for (AxoAttribute a : obj.getAttributes()) {
                attribs.add(a.getName());
            }
        }
        if (!attribs.isEmpty()) {
            m.put("attribs", attribs);
        }
        return m;
    }

    // ---- Applying a structured patch plan ----

    public static Map<String, Object> applyPatchPlan(final PatchModel preferredPatch, final Map<String, Object> plan) throws Exception {
        if (plan == null) {
            throw new IllegalArgumentException("Patch plan is null");
        }
        return runOnEdt(() -> {
            List<String> warnings = new ArrayList<>();
            List<String> createdCustom = new ArrayList<>();
            List<String> createdObjects = new ArrayList<>();
            List<String> deletedObjects = new ArrayList<>();
            int connectionsAdded = 0;
            int paramsSet = 0;

            String mode = MiniJson.getString(plan, "mode", "current_patch").toLowerCase(Locale.ROOT);
            boolean createNew = "new_patch".equals(mode) || "new".equals(mode);

            PatchModel target = preferredPatch;
            PatchFrame targetFrame = null;
            if (createNew || target == null) {
                if (createNew) {
                    targetFrame = createNewPatchFrame();
                    target = targetFrame.getDModel();
                } else {
                    targetFrame = getActivePatchFrame();
                    if (targetFrame != null) {
                        target = targetFrame.getDModel();
                    } else {
                        targetFrame = createNewPatchFrame();
                        target = targetFrame.getDModel();
                    }
                }
            } else {
                for (PatchFrame pf : getOpenPatchFrames()) {
                    if (pf.getDModel() == target) {
                        targetFrame = pf;
                        break;
                    }
                }
            }

            PatchController ctrl = target.getController();
            ctrl.addMetaUndo("AI Patcher Edit");

            // 1. Optional clear
            if (MiniJson.getBoolean(plan, "clear", false)) {
                List<IAxoObjectInstance> existing = new ArrayList<>(target.getObjectInstances());
                for (IAxoObjectInstance oi : existing) {
                    ctrl.delete(oi);
                }
            }

            // 2. Optional deletions
            List<Object> toDelete = MiniJson.asList(plan.get("delete_objects"));
            if (toDelete != null) {
                for (Object item : toDelete) {
                    String name = MiniJson.asString(item);
                    IAxoObjectInstance inst = findInstanceByName(target, name);
                    if (inst != null) {
                        ctrl.delete(inst);
                        deletedObjects.add(name);
                    } else {
                        warnings.add("Delete skipped (object not found): " + name);
                    }
                }
            }

            // 3. Create any custom .axo objects first
            List<Object> customObjs = MiniJson.asList(plan.get("custom_objects"));
            if (customObjs != null) {
                for (Object co : customObjs) {
                    Map<String, Object> spec = MiniJson.asMap(co);
                    if (spec == null) {
                        continue;
                    }
                    try {
                        Map<String, Object> cRes = createCustomObjectOnEdt(target, spec, false);
                        String cid = MiniJson.getString(cRes, "id", "");
                        createdCustom.add(cid);
                        if (MiniJson.getBoolean(spec, "add_to_patch", false)) {
                            String instName = MiniJson.getString(cRes, "instance_name", "");
                            if (!instName.isEmpty()) {
                                createdObjects.add(instName + " (" + cid + ")");
                            }
                        }
                    } catch (Exception ex) {
                        warnings.add("Custom object failed: " + ex.getMessage());
                    }
                }
            }

            // Single custom_object shortcut (when user asks to create 1 custom object)
            Map<String, Object> singleCustom = MiniJson.asMap(plan.get("custom_object"));
            if (singleCustom != null) {
                try {
                    boolean addToPatch = MiniJson.getBoolean(singleCustom, "add_to_patch", true);
                    Map<String, Object> cRes = createCustomObjectOnEdt(target, singleCustom, addToPatch);
                    String cid = MiniJson.getString(cRes, "id", "");
                    createdCustom.add(cid);
                    String instName = MiniJson.getString(cRes, "instance_name", "");
                    if (!instName.isEmpty()) {
                        createdObjects.add(instName + " (" + cid + ")");
                    }
                } catch (Exception ex) {
                    warnings.add("Custom object failed: " + ex.getMessage());
                }
            }

            // 4. Add objects
            Map<String, IAxoObjectInstance> createdMap = new HashMap<>();
            List<Object> objects = MiniJson.asList(plan.get("objects"));
            if (objects != null) {
                int autoIndex = 0;
                int baseY = findNextFreeY(target);
                for (Object item : objects) {
                    Map<String, Object> om = MiniJson.asMap(item);
                    if (om == null) {
                        continue;
                    }
                    String typeId = MiniJson.getString(om, "type", MiniJson.getString(om, "id", ""));
                    String desiredName = MiniJson.getString(om, "name", "");
                    IAxoObject axoType = resolveObjectType(typeId);
                    if (axoType == null) {
                        warnings.add("Unknown object type: '" + typeId + "'");
                        continue;
                    }
                    int x;
                    int y;
                    if (om.containsKey("x") && om.containsKey("y")) {
                        x = snapGrid(MiniJson.getInt(om, "x", 28));
                        y = snapGrid(MiniJson.getInt(om, "y", 28));
                    } else {
                        int col = autoIndex % 4;
                        int row = autoIndex / 4;
                        x = 28 + col * 210;
                        y = baseY + row * 196;
                    }
                    autoIndex++;

                    IAxoObjectInstance inst = ctrl.addObjectInstance(axoType, new Point(x, y));
                    if (inst == null) {
                        warnings.add("Failed to add object: '" + typeId + "'");
                        continue;
                    }
                    if (!desiredName.isEmpty()) {
                        try {
                            inst.getController().changeInstanceName(desiredName);
                        } catch (Throwable ignored) {
                            inst.setInstanceName(desiredName);
                        }
                        createdMap.put(desiredName, inst);
                    }
                    createdMap.put(inst.getInstanceName(), inst);
                    createdObjects.add(inst.getInstanceName() + " (" + axoType.getId() + ")");

                    // Apply params
                    Map<String, Object> params = MiniJson.asMap(om.get("params"));
                    if (params != null) {
                        for (Map.Entry<String, Object> pe : params.entrySet()) {
                            if (applyParameterValue(inst, pe.getKey(), pe.getValue())) {
                                paramsSet++;
                            } else {
                                warnings.add("Param not found on " + inst.getInstanceName() + ": " + pe.getKey());
                            }
                        }
                    }

                    // Apply attribs
                    Map<String, Object> attribs = MiniJson.asMap(om.get("attribs"));
                    if (attribs != null) {
                        for (Map.Entry<String, Object> ae : attribs.entrySet()) {
                            if (applyAttributeValue(inst, ae.getKey(), ae.getValue())) {
                                paramsSet++;
                            } else {
                                warnings.add("Attribute not found on " + inst.getInstanceName() + ": " + ae.getKey());
                            }
                        }
                    }
                }
            }

            // 5. Optional parameter updates on existing objects
            List<Object> setParams = MiniJson.asList(plan.get("set_params"));
            if (setParams != null) {
                for (Object item : setParams) {
                    Map<String, Object> pm = MiniJson.asMap(item);
                    if (pm == null) {
                        continue;
                    }
                    String objName = MiniJson.getString(pm, "object", MiniJson.getString(pm, "name", ""));
                    String paramName = MiniJson.getString(pm, "param", MiniJson.getString(pm, "attrib", ""));
                    Object val = pm.get("value");
                    IAxoObjectInstance inst = createdMap.containsKey(objName)
                            ? createdMap.get(objName)
                            : findInstanceByName(target, objName);
                    if (inst == null) {
                        warnings.add("set_params: object not found: " + objName);
                        continue;
                    }
                    if (applyParameterValue(inst, paramName, val) || applyAttributeValue(inst, paramName, val)) {
                        paramsSet++;
                    } else {
                        warnings.add("set_params: param/attrib '" + paramName + "' not found on " + objName);
                    }
                }
            }

            // 6. Wire connections
            List<Object> connections = MiniJson.asList(plan.get("connections"));
            if (connections != null) {
                for (Object item : connections) {
                    Map<String, Object> cm = MiniJson.asMap(item);
                    if (cm == null) {
                        continue;
                    }
                    String fromObj = MiniJson.getString(cm, "from", MiniJson.getString(cm, "src", ""));
                    String outletName = MiniJson.getString(cm, "outlet", MiniJson.getString(cm, "src_outlet", ""));
                    String toObj = MiniJson.getString(cm, "to", MiniJson.getString(cm, "dst", ""));
                    String inletName = MiniJson.getString(cm, "inlet", MiniJson.getString(cm, "dst_inlet", ""));

                    IAxoObjectInstance src = createdMap.containsKey(fromObj)
                            ? createdMap.get(fromObj)
                            : findInstanceByName(target, fromObj);
                    IAxoObjectInstance dst = createdMap.containsKey(toObj)
                            ? createdMap.get(toObj)
                            : findInstanceByName(target, toObj);

                    if (src == null) {
                        warnings.add("Connection skipped: source object not found: '" + fromObj + "'");
                        continue;
                    }
                    if (dst == null) {
                        warnings.add("Connection skipped: destination object not found: '" + toObj + "'");
                        continue;
                    }
                    OutletInstance outInst = findOutlet(src, outletName);
                    InletInstance inInst = findInlet(dst, inletName);
                    if (outInst == null) {
                        warnings.add("Outlet '" + outletName + "' not found on " + src.getInstanceName());
                        continue;
                    }
                    if (inInst == null) {
                        warnings.add("Inlet '" + inletName + "' not found on " + dst.getInstanceName());
                        continue;
                    }
                    Net net = ctrl.addConnection(inInst, outInst);
                    if (net != null) {
                        connectionsAdded++;
                    } else {
                        warnings.add("Incompatible connection: " + src.getInstanceName() + "." + outInst.getName()
                                + " -> " + dst.getInstanceName() + "." + inInst.getName());
                    }
                }
            }

            ctrl.fixNegativeObjectCoordinates();
            HostLiveSession.notifyTopologyChanged(target);
            if (targetFrame != null) {
                targetFrame.toFront();
                targetFrame.repaint();
            }

            Map<String, Object> res = new LinkedHashMap<>();
            res.put("ok", Boolean.TRUE);
            res.put("created_custom_objects", createdCustom);
            res.put("created_objects", createdObjects);
            res.put("deleted_objects", deletedObjects);
            res.put("connections_added", Integer.valueOf(connectionsAdded));
            res.put("params_set", Integer.valueOf(paramsSet));
            res.put("warnings", warnings);
            return res;
        });
    }

    // ---- Custom .axo object creation ----

    public static Map<String, Object> createCustomObject(final PatchModel targetPatch, final Map<String, Object> spec) throws Exception {
        return runOnEdt(() -> createCustomObjectOnEdt(targetPatch, spec, MiniJson.getBoolean(spec, "add_to_patch", true)));
    }

    private static Map<String, Object> createCustomObjectOnEdt(PatchModel targetPatch, Map<String, Object> spec, boolean defaultAddToPatch) throws Exception {
        String category = sanitizeSegment(MiniJson.getString(spec, "category", "ai"));
        if (category.isEmpty()) {
            category = "ai";
        }
        String rawId = MiniJson.getString(spec, "id", MiniJson.getString(spec, "name", "custom_obj"));
        String shortName = rawId.contains("/") ? rawId.substring(rawId.lastIndexOf('/') + 1) : rawId;
        shortName = sanitizeObjectName(shortName);
        if (shortName.isEmpty()) {
            shortName = "ai_obj_" + (System.currentTimeMillis() % 10000);
        }
        String fullId = rawId.contains("/") ? rawId.trim() : (category + "/" + shortName);

        String xml = MiniJson.getString(spec, "xml", "");
        if (xml.isEmpty()) {
            xml = buildAxoXmlFromSpec(shortName, spec);
        }

        // Validate XML by deserializing with SimpleXML Persister
        Serializer serializer = new Persister();
        AxoObjectFile objFile;
        try {
            objFile = serializer.read(AxoObjectFile.class, new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        } catch (Exception ex) {
            throw new IOException("Invalid .axo XML: " + ex.getMessage(), ex);
        }
        if (objFile == null || objFile.objs == null || objFile.objs.isEmpty()) {
            throw new IOException("Parsed .axo XML contains no object definitions");
        }

        AxoObjectAbstract loadedObj = objFile.objs.get(0);
        loadedObj.id = fullId;
        loadedObj.shortId = shortName;
        if (loadedObj.getUUID() == null || loadedObj.getUUID().isEmpty()) {
            loadedObj.setUUID(UUID.randomUUID().toString());
        }

        boolean saveToLib = MiniJson.getBoolean(spec, "save_to_library", true);
        String savedPath = "";
        if (saveToLib) {
            File libRoot = new File(Axoloti.defaultObjectLibraryDirectory(), "objects");
            File catDir = new File(libRoot, category);
            if (!catDir.exists()) {
                catDir.mkdirs();
            }
            File axoFile = new File(catDir, shortName + ".axo");
            try (Writer w = new OutputStreamWriter(new FileOutputStream(axoFile), StandardCharsets.UTF_8)) {
                w.write(xml);
            }
            savedPath = axoFile.getAbsolutePath();
            loadedObj.setPath(savedPath);
        }

        registerObjectInLibrary(loadedObj, category);

        String instanceName = "";
        boolean addToPatch = MiniJson.getBoolean(spec, "add_to_patch", defaultAddToPatch);
        if (addToPatch) {
            PatchModel pm = targetPatch;
            if (pm == null) {
                PatchFrame pf = getActivePatchFrame();
                pm = pf != null ? pf.getDModel() : createNewPatchFrame().getDModel();
            }
            int x = snapGrid(MiniJson.getInt(spec, "x", 56));
            int y = snapGrid(MiniJson.getInt(spec, "y", findNextFreeY(pm)));
            IAxoObjectInstance inst = pm.getController().addObjectInstance(loadedObj, new Point(x, y));
            if (inst != null) {
                instanceName = inst.getInstanceName();
                HostLiveSession.notifyTopologyChanged(pm);
            }
        }

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("ok", Boolean.TRUE);
        res.put("id", fullId);
        res.put("uuid", loadedObj.getUUID());
        res.put("file", savedPath);
        res.put("instance_name", instanceName);
        return res;
    }

    @SuppressWarnings("unchecked")
    private static void registerObjectInLibrary(AxoObjectAbstract obj, String category) {
        AxoObjects axo = AxoObjects.getAxoObjects();
        if (axo == null) {
            return;
        }
        if (axo.objectList != null) {
            // Replace any previous object with same ID
            for (int i = axo.objectList.size() - 1; i >= 0; i--) {
                IAxoObject existing = axo.objectList.get(i);
                if (existing != null && obj.getId().equals(existing.getId())) {
                    axo.objectList.remove(i);
                }
            }
            axo.objectList.add(obj);
        }
        // Register in objectUUIDMap via reflection (package-private field)
        try {
            Field f = AxoObjects.class.getDeclaredField("objectUUIDMap");
            f.setAccessible(true);
            Map<String, IAxoObject> uuidMap = (Map<String, IAxoObject>) f.get(axo);
            if (uuidMap != null && obj.getUUID() != null) {
                uuidMap.put(obj.getUUID(), obj);
            }
        } catch (Throwable ignored) {
        }
        // Register in objectTree so it appears in ObjectSearchFrame immediately
        if (axo.objectTree != null) {
            AxoObjectTreeNode node = axo.objectTree;
            String[] parts = category.split("/");
            for (String p : parts) {
                if (p.isEmpty()) {
                    continue;
                }
                AxoObjectTreeNode child = node.subNodes.get(p);
                if (child == null) {
                    child = new AxoObjectTreeNode(p);
                    node.subNodes.put(p, child);
                }
                node = child;
            }
            for (int i = node.objects.size() - 1; i >= 0; i--) {
                if (obj.getId().equals(node.objects.get(i).getId())) {
                    node.objects.remove(i);
                }
            }
            node.objects.add(obj);
        }
    }

    /**
     * Builds a valid Axoloti/Akso .axo XML document from a structured JSON object spec.
     */
    public static String buildAxoXmlFromSpec(String shortId, Map<String, Object> spec) {
        String uuid = UUID.randomUUID().toString();
        String desc = xmlEscape(MiniJson.getString(spec, "description", "AI-generated Akso object"));
        String author = xmlEscape(MiniJson.getString(spec, "author", "Akso AI"));
        String license = xmlEscape(MiniJson.getString(spec, "license", "GPL"));

        StringBuilder sb = new StringBuilder();
        sb.append("<objdefs appVersion=\"1.0.12\">\n");
        sb.append("   <obj.normal id=\"").append(xmlEscape(shortId)).append("\" uuid=\"").append(uuid).append("\">\n");
        sb.append("      <sDescription>").append(desc).append("</sDescription>\n");
        sb.append("      <author>").append(author).append("</author>\n");
        sb.append("      <license>").append(license).append("</license>\n");

        // Inlets
        sb.append("      <inlets>\n");
        List<Object> inlets = MiniJson.asList(spec.get("inlets"));
        if (inlets != null) {
            for (Object o : inlets) {
                Map<String, Object> m = MiniJson.asMap(o);
                if (m == null) {
                    continue;
                }
                String tag = normalizeInletTag(MiniJson.getString(m, "type", "frac32buffer"));
                String name = xmlEscape(MiniJson.getString(m, "name", "in"));
                String d = xmlEscape(MiniJson.getString(m, "description", name));
                sb.append("         <").append(tag).append(" name=\"").append(name)
                        .append("\" description=\"").append(d).append("\"/>\n");
            }
        }
        sb.append("      </inlets>\n");

        // Outlets
        sb.append("      <outlets>\n");
        List<Object> outlets = MiniJson.asList(spec.get("outlets"));
        if (outlets != null) {
            for (Object o : outlets) {
                Map<String, Object> m = MiniJson.asMap(o);
                if (m == null) {
                    continue;
                }
                String tag = normalizeOutletTag(MiniJson.getString(m, "type", "frac32buffer"));
                String name = xmlEscape(MiniJson.getString(m, "name", "out"));
                String d = xmlEscape(MiniJson.getString(m, "description", name));
                sb.append("         <").append(tag).append(" name=\"").append(name)
                        .append("\" description=\"").append(d).append("\"/>\n");
            }
        }
        sb.append("      </outlets>\n");

        sb.append("      <displays/>\n");

        // Params
        sb.append("      <params>\n");
        List<Object> params = MiniJson.asList(spec.get("params"));
        if (params != null) {
            for (Object o : params) {
                Map<String, Object> m = MiniJson.asMap(o);
                if (m == null) {
                    continue;
                }
                String tag = normalizeParamTag(MiniJson.getString(m, "type", "frac32.u.map"));
                String name = xmlEscape(MiniJson.getString(m, "name", "p1"));
                String d = xmlEscape(MiniJson.getString(m, "description", name));
                if (tag.contains("int32")) {
                    int min = MiniJson.getInt(m, "min", 0);
                    int max = MiniJson.getInt(m, "max", 16);
                    sb.append("         <").append(tag).append(" name=\"").append(name)
                            .append("\" description=\"").append(d).append("\">\n");
                    if (tag.equals("int32")) {
                        sb.append("            <MinValue i=\"").append(min).append("\"/>\n");
                    }
                    sb.append("            <MaxValue i=\"").append(max).append("\"/>\n");
                    sb.append("         </").append(tag).append(">\n");
                } else {
                    sb.append("         <").append(tag).append(" name=\"").append(name)
                            .append("\" description=\"").append(d).append("\"/>\n");
                }
            }
        }
        sb.append("      </params>\n");

        // Attributes
        sb.append("      <attribs/>\n");

        appendCodeTag(sb, "code.declaration", MiniJson.getString(spec, "code_declaration", ""));
        appendCodeTag(sb, "code.init", MiniJson.getString(spec, "code_init", ""));
        appendCodeTag(sb, "code.krate", MiniJson.getString(spec, "code_krate", ""));
        appendCodeTag(sb, "code.srate", MiniJson.getString(spec, "code_srate", ""));
        appendCodeTag(sb, "code.midihandler", MiniJson.getString(spec, "code_midihandler", ""));

        sb.append("   </obj.normal>\n");
        sb.append("</objdefs>\n");
        return sb.toString();
    }

    private static void appendCodeTag(StringBuilder sb, String tag, String code) {
        if (code != null && !code.trim().isEmpty()) {
            String safe = code.replace("]]>", "]]]]><![CDATA[>");
            sb.append("      <").append(tag).append("><![CDATA[").append(safe).append("]]></").append(tag).append(">\n");
        }
    }

    private static String normalizeInletTag(String t) {
        String s = t.trim().toLowerCase(Locale.ROOT);
        if (s.equals("audio") || s.equals("frac32buffer") || s.equals("frac32buffer.bipolar") || s.equals("frac32buffer.positive")) {
            return s.equals("audio") ? "frac32buffer" : s;
        }
        if (s.equals("frac32") || s.equals("frac32.bipolar") || s.equals("frac32.positive")
                || s.equals("bool32") || s.equals("bool32.rising") || s.equals("bool32.risingfalling")
                || s.equals("int32") || s.equals("int32.positive") || s.equals("int32.bipolar")) {
            return s;
        }
        return "frac32";
    }

    private static String normalizeOutletTag(String t) {
        String s = t.trim().toLowerCase(Locale.ROOT);
        if (s.equals("audio") || s.equals("frac32buffer") || s.equals("frac32buffer.bipolar") || s.equals("frac32buffer.positive")) {
            return s.equals("audio") ? "frac32buffer" : s;
        }
        if (s.equals("frac32") || s.equals("frac32.bipolar") || s.equals("frac32.positive")
                || s.equals("bool32") || s.equals("bool32.pulse")
                || s.equals("int32") || s.equals("int32.positive") || s.equals("int32.bipolar")) {
            return s;
        }
        return "frac32";
    }

    private static String normalizeParamTag(String t) {
        String s = t.trim().toLowerCase(Locale.ROOT);
        if (s.startsWith("frac32.") || s.startsWith("int32") || s.startsWith("bool32.")) {
            return s;
        }
        return "frac32.u.map";
    }

    // ---- Helpers ----

    public static IAxoObjectInstance findInstanceByName(PatchModel pm, String name) {
        if (pm == null || name == null || pm.getObjectInstances() == null) {
            return null;
        }
        for (IAxoObjectInstance oi : pm.getObjectInstances()) {
            if (name.equals(oi.getInstanceName())) {
                return oi;
            }
        }
        for (IAxoObjectInstance oi : pm.getObjectInstances()) {
            if (name.equalsIgnoreCase(oi.getInstanceName())) {
                return oi;
            }
        }
        return null;
    }

    private static OutletInstance findOutlet(IAxoObjectInstance oi, String name) {
        List<OutletInstance> list = oi.getOutletInstances();
        if (list == null || list.isEmpty()) {
            return null;
        }
        if (name != null && !name.isEmpty()) {
            for (OutletInstance o : list) {
                if (name.equals(o.getName())) {
                    return o;
                }
            }
            for (OutletInstance o : list) {
                if (name.equalsIgnoreCase(o.getName())) {
                    return o;
                }
            }
        }
        return list.size() == 1 ? list.get(0) : null;
    }

    private static InletInstance findInlet(IAxoObjectInstance oi, String name) {
        List<InletInstance> list = oi.getInletInstances();
        if (list == null || list.isEmpty()) {
            return null;
        }
        if (name != null && !name.isEmpty()) {
            for (InletInstance i : list) {
                if (name.equals(i.getName())) {
                    return i;
                }
            }
            for (InletInstance i : list) {
                if (name.equalsIgnoreCase(i.getName())) {
                    return i;
                }
            }
        }
        return list.size() == 1 ? list.get(0) : null;
    }

    public static boolean applyParameterValue(IAxoObjectInstance inst, String paramName, Object value) {
        if (inst == null || paramName == null || inst.getParameterInstances() == null) {
            return false;
        }
        ParameterInstance target = null;
        for (ParameterInstance pi : inst.getParameterInstances()) {
            if (paramName.equals(pi.getName())) {
                target = pi;
                break;
            }
        }
        if (target == null) {
            for (ParameterInstance pi : inst.getParameterInstances()) {
                if (paramName.equalsIgnoreCase(pi.getName())) {
                    target = pi;
                    break;
                }
            }
        }
        if (target == null) {
            return false;
        }
        try {
            Object coerced = coerceParamValue(target, value);
            if (target.getController() != null) {
                target.getController().changeValue(coerced);
            } else {
                target.setValue(coerced);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Object coerceParamValue(ParameterInstance pi, Object value) {
        if (pi instanceof ParameterInstanceFrac32) {
            double d = toDouble(value, 0.0);
            ParameterInstanceFrac32 pf = (ParameterInstanceFrac32) pi;
            double min = pf.getMin();
            double max = pf.getMax();
            if (d < min) d = min;
            if (d > max) d = max;
            return Double.valueOf(d);
        }
        if (pi instanceof ParameterInstanceInt32 || pi instanceof ParameterInstanceBin) {
            int iv;
            if (value instanceof Boolean) {
                iv = ((Boolean) value) ? 1 : 0;
            } else {
                iv = (int) Math.round(toDouble(value, 0.0));
            }
            return Integer.valueOf(iv);
        }
        return value;
    }

    public static boolean applyAttributeValue(IAxoObjectInstance inst, String attrName, Object value) {
        if (inst == null || attrName == null || inst.getAttributeInstances() == null) {
            return false;
        }
        AttributeInstance target = null;
        for (AttributeInstance ai : inst.getAttributeInstances()) {
            if (attrName.equals(ai.getName())) {
                target = ai;
                break;
            }
        }
        if (target == null) {
            for (AttributeInstance ai : inst.getAttributeInstances()) {
                if (attrName.equalsIgnoreCase(ai.getName())) {
                    target = ai;
                    break;
                }
            }
        }
        if (target == null) {
            return false;
        }
        try {
            Object coerced = (target instanceof AttributeInstanceInt)
                    ? Integer.valueOf((int) Math.round(toDouble(value, 0.0)))
                    : String.valueOf(value);
            if (target.getController() != null) {
                target.getController().changeValue(coerced);
            } else {
                target.setValue(coerced);
            }
            return true;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static double toDouble(Object v, double def) {
        if (v instanceof Number) {
            return ((Number) v).doubleValue();
        }
        if (v instanceof Boolean) {
            return ((Boolean) v) ? 1.0 : 0.0;
        }
        if (v instanceof String) {
            try {
                return Double.parseDouble(((String) v).trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return def;
    }

    private static int findNextFreeY(PatchModel pm) {
        int maxY = 28;
        if (pm != null && pm.getObjectInstances() != null && !pm.getObjectInstances().isEmpty()) {
            for (IAxoObjectInstance oi : pm.getObjectInstances()) {
                if (oi.getY() + 180 > maxY) {
                    maxY = oi.getY() + 180;
                }
            }
        }
        return snapGrid(maxY);
    }

    private static int snapGrid(int v) {
        if (v < 14) {
            v = 14;
        }
        return (v / 14) * 14;
    }

    private static String sanitizeSegment(String s) {
        return s.replaceAll("[^a-zA-Z0-9_\\-/]", "").replaceAll("^/+|/+$", "");
    }

    private static String sanitizeObjectName(String s) {
        return s.replaceAll("[^a-zA-Z0-9_\\-]", "_").replaceAll("^_+|_+$", "");
    }

    private static String xmlEscape(String s) {
        if (s == null) {
            return "";
        }
        return s.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;")
                .replace("\"", "&quot;");
    }

    private static final class ScoredObj {
        final IAxoObject obj;
        final int score;

        ScoredObj(IAxoObject obj, int score) {
            this.obj = obj;
            this.score = score;
        }
    }
}
