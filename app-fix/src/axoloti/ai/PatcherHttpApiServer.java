package axoloti.ai;

import axoloti.patch.PatchModel;
import axoloti.preferences.Preferences;
import axoloti.swingui.patch.PatchFrame;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Embedded local HTTP/JSON API server (127.0.0.1) allowing external AI agents,
 * MCP bridges, or scripts to inspect and manipulate Akso Patcher directly.
 */
public final class PatcherHttpApiServer {

    private static final Logger LOG = Logger.getLogger(PatcherHttpApiServer.class.getName());

    private static HttpServer server;
    private static int boundPort = -1;
    private static String lastError = "";

    private PatcherHttpApiServer() {
    }

    public static synchronized void syncWithPreferences() {
        Preferences p = Preferences.getPreferences();
        boolean enabled = p.isAiApiServerEnabled();
        int port = p.getAiApiServerPort();
        if (!enabled) {
            stop();
            return;
        }
        if (server != null && boundPort == port) {
            return;
        }
        stop();
        start(port);
    }

    public static synchronized boolean start(int port) {
        if (server != null && boundPort == port) {
            return true;
        }
        stop();
        try {
            InetSocketAddress addr = new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port);
            HttpServer s = HttpServer.create(addr, 16);
            s.setExecutor(Executors.newCachedThreadPool(r -> {
                Thread t = new Thread(r, "AksoPatcherApi");
                t.setDaemon(true);
                return t;
            }));
            s.createContext("/api/", new ApiRouter());
            s.start();
            server = s;
            boundPort = port;
            lastError = "";
            LOG.log(Level.INFO, "Akso Patcher AI HTTP API listening on http://127.0.0.1:{0}/api/status", Integer.valueOf(port));
            return true;
        } catch (IOException ex) {
            lastError = ex.getMessage();
            LOG.log(Level.WARNING, "Failed to start Akso Patcher HTTP API on port " + port, ex);
            return false;
        }
    }

    public static synchronized void stop() {
        if (server != null) {
            try {
                server.stop(0);
            } catch (Throwable ignored) {
            }
            server = null;
            boundPort = -1;
        }
    }

    public static synchronized boolean isRunning() {
        return server != null;
    }

    public static synchronized int getBoundPort() {
        return boundPort;
    }

    public static synchronized String getLastError() {
        return lastError;
    }

    private static final class ApiRouter implements HttpHandler {

        @Override
        public void handle(HttpExchange ex) throws IOException {
            // Basic CORS for local tools
            ex.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            ex.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, DELETE, OPTIONS");
            ex.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
            if ("OPTIONS".equalsIgnoreCase(ex.getRequestMethod())) {
                ex.sendResponseHeaders(204, -1);
                ex.close();
                return;
            }

            String method = ex.getRequestMethod().toUpperCase(Locale.ROOT);
            String path = ex.getRequestURI().getPath();
            Map<String, String> query = parseQuery(ex.getRequestURI().getRawQuery());

            try {
                if ("GET".equals(method) && "/api/status".equals(path)) {
                    Preferences prefs = Preferences.getPreferences();
                    Map<String, Object> resp = new LinkedHashMap<>();
                    resp.put("ok", Boolean.TRUE);
                    resp.put("app", "Akso Patcher Reborn");
                    resp.put("port", Integer.valueOf(getBoundPort()));
                    resp.put("ai_provider", prefs.getAiProviderId());
                    resp.put("ai_model", prefs.getAiModel());
                    resp.put("open_patches", Integer.valueOf(PatcherApi.listOpenPatches().size()));
                    sendJson(ex, 200, resp);
                    return;
                }

                if ("GET".equals(method) && "/api/patches".equals(path)) {
                    sendJson(ex, 200, MiniJson.obj("ok", Boolean.TRUE, "patches", PatcherApi.listOpenPatches()));
                    return;
                }

                if ("GET".equals(method) && "/api/patch".equals(path)) {
                    int idx = parseInt(query.get("index"), -1);
                    PatchModel pm = PatcherApi.getPatchByIndex(idx);
                    if (pm == null) {
                        sendJson(ex, 404, MiniJson.obj("ok", Boolean.FALSE, "error", "No open patch"));
                        return;
                    }
                    Map<String, Object> state = PatcherApi.inspectPatch(pm);
                    state.put("ok", Boolean.TRUE);
                    sendJson(ex, 200, state);
                    return;
                }

                if ("POST".equals(method) && "/api/patch/new".equals(path)) {
                    PatchFrame pf = PatcherApi.createNewPatchFrame();
                    sendJson(ex, 200, MiniJson.obj(
                            "ok", Boolean.TRUE,
                            "title", pf.getTitle(),
                            "open_patches", Integer.valueOf(PatcherApi.listOpenPatches().size())));
                    return;
                }

                if ("POST".equals(method) && "/api/patch/apply".equals(path)) {
                    Map<String, Object> body = readJsonBody(ex);
                    int idx = MiniJson.getInt(body, "patch_index", -1);
                    PatchModel pm = idx >= 0 ? PatcherApi.getPatchByIndex(idx) : null;
                    Map<String, Object> res = PatcherApi.applyPatchPlan(pm, body);
                    sendJson(ex, 200, res);
                    return;
                }

                if ("POST".equals(method) && "/api/patch/object".equals(path)) {
                    Map<String, Object> body = readJsonBody(ex);
                    Map<String, Object> plan = MiniJson.obj(
                            "mode", "current_patch",
                            "objects", Collections.singletonList(body));
                    Map<String, Object> res = PatcherApi.applyPatchPlan(null, plan);
                    sendJson(ex, 200, res);
                    return;
                }

                if ("DELETE".equals(method) && "/api/patch/object".equals(path)) {
                    String name = query.get("name");
                    if (name == null || name.isEmpty()) {
                        Map<String, Object> body = readJsonBody(ex);
                        name = MiniJson.getString(body, "name", "");
                    }
                    Map<String, Object> plan = MiniJson.obj(
                            "mode", "current_patch",
                            "delete_objects", Collections.singletonList(name));
                    sendJson(ex, 200, PatcherApi.applyPatchPlan(null, plan));
                    return;
                }

                if ("POST".equals(method) && "/api/patch/connect".equals(path)) {
                    Map<String, Object> body = readJsonBody(ex);
                    Map<String, Object> plan = MiniJson.obj(
                            "mode", "current_patch",
                            "connections", Collections.singletonList(body));
                    sendJson(ex, 200, PatcherApi.applyPatchPlan(null, plan));
                    return;
                }

                if ("POST".equals(method) && "/api/patch/param".equals(path)) {
                    Map<String, Object> body = readJsonBody(ex);
                    Map<String, Object> plan = MiniJson.obj(
                            "mode", "current_patch",
                            "set_params", Collections.singletonList(body));
                    sendJson(ex, 200, PatcherApi.applyPatchPlan(null, plan));
                    return;
                }

                if ("GET".equals(method) && "/api/objects/search".equals(path)) {
                    String q = query.get("q");
                    int limit = parseInt(query.get("limit"), 30);
                    List<Map<String, Object>> objs = PatcherApi.searchObjects(q, limit);
                    sendJson(ex, 200, MiniJson.obj("ok", Boolean.TRUE, "count", Integer.valueOf(objs.size()), "objects", objs));
                    return;
                }

                if ("GET".equals(method) && "/api/objects/info".equals(path)) {
                    String id = query.get("id");
                    Map<String, Object> info = PatcherApi.getObjectInfo(id);
                    if (info == null) {
                        sendJson(ex, 404, MiniJson.obj("ok", Boolean.FALSE, "error", "Object not found: " + id));
                        return;
                    }
                    info.put("ok", Boolean.TRUE);
                    sendJson(ex, 200, info);
                    return;
                }

                if ("POST".equals(method) && "/api/objects/create".equals(path)) {
                    Map<String, Object> body = readJsonBody(ex);
                    Map<String, Object> res = PatcherApi.createCustomObject(null, body);
                    sendJson(ex, 200, res);
                    return;
                }

                if ("POST".equals(method) && "/api/ai/prompt".equals(path)) {
                    Map<String, Object> body = readJsonBody(ex);
                    String prompt = MiniJson.getString(body, "prompt", "");
                    if (prompt.isEmpty()) {
                        sendJson(ex, 400, MiniJson.obj("ok", Boolean.FALSE, "error", "Missing 'prompt' field"));
                        return;
                    }
                    String modeStr = MiniJson.getString(body, "mode", "current_patch").toLowerCase(Locale.ROOT);
                    AiPromptBuilder.Mode mode = "new_patch".equals(modeStr)
                            ? AiPromptBuilder.Mode.NEW_PATCH
                            : ("custom_object".equals(modeStr) ? AiPromptBuilder.Mode.CUSTOM_OBJECT : AiPromptBuilder.Mode.CURRENT_PATCH);
                    boolean apply = MiniJson.getBoolean(body, "apply", true);

                    PatchFrame active = PatcherApi.getActivePatchFrame();
                    PatchModel pm = active != null ? active.getDModel() : null;
                    String sysPrompt = AiPromptBuilder.buildSystemPrompt(mode, pm, prompt);
                    String rawReply = AiAgentClient.sendPrompt(sysPrompt, prompt);
                    String jsonStr = MiniJson.extractJsonObject(rawReply);
                    Map<String, Object> plan = jsonStr != null ? MiniJson.parseObject(jsonStr) : null;

                    Map<String, Object> resp = new LinkedHashMap<>();
                    resp.put("ok", Boolean.TRUE);
                    resp.put("raw_reply", rawReply);
                    if (plan != null) {
                        resp.put("plan", plan);
                        if (apply) {
                            resp.put("applied", PatcherApi.applyPatchPlan(pm, plan));
                        }
                    } else {
                        resp.put("ok", Boolean.FALSE);
                        resp.put("error", "AI reply did not contain a valid JSON patch plan");
                    }
                    sendJson(ex, 200, resp);
                    return;
                }

                sendJson(ex, 404, MiniJson.obj("ok", Boolean.FALSE, "error", "Unknown endpoint: " + method + " " + path));
            } catch (Exception e) {
                LOG.log(Level.WARNING, "Patcher HTTP API error on " + path, e);
                sendJson(ex, 500, MiniJson.obj("ok", Boolean.FALSE, "error", e.getMessage() != null ? e.getMessage() : e.toString()));
            }
        }
    }

    private static Map<String, Object> readJsonBody(HttpExchange ex) throws IOException {
        InputStream is = ex.getRequestBody();
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        byte[] buf = new byte[2048];
        int n;
        while ((n = is.read(buf)) != -1) {
            baos.write(buf, 0, n);
        }
        String raw = new String(baos.toByteArray(), StandardCharsets.UTF_8).trim();
        if (raw.isEmpty()) {
            return new LinkedHashMap<>();
        }
        Map<String, Object> m = MiniJson.parseObject(raw);
        if (m == null) {
            throw new IOException("Request body must be a JSON object");
        }
        return m;
    }

    private static void sendJson(HttpExchange ex, int status, Object payload) throws IOException {
        byte[] bytes = MiniJson.stringifyPretty(payload).getBytes(StandardCharsets.UTF_8);
        ex.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        ex.sendResponseHeaders(status, bytes.length);
        try (OutputStream os = ex.getResponseBody()) {
            os.write(bytes);
        }
        ex.close();
    }

    private static Map<String, String> parseQuery(String rawQuery) {
        Map<String, String> map = new LinkedHashMap<>();
        if (rawQuery == null || rawQuery.isEmpty()) {
            return map;
        }
        for (String pair : rawQuery.split("&")) {
            int eq = pair.indexOf('=');
            try {
                if (eq > 0) {
                    String k = URLDecoder.decode(pair.substring(0, eq), "UTF-8");
                    String v = URLDecoder.decode(pair.substring(eq + 1), "UTF-8");
                    map.put(k, v);
                } else if (!pair.isEmpty()) {
                    map.put(URLDecoder.decode(pair, "UTF-8"), "");
                }
            } catch (Exception ignored) {
            }
        }
        return map;
    }

    private static int parseInt(String s, int def) {
        if (s == null || s.isEmpty()) {
            return def;
        }
        try {
            return Integer.parseInt(s.trim());
        } catch (NumberFormatException e) {
            return def;
        }
    }
}
