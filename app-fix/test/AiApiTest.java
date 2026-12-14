import axoloti.ai.AiAgentDetector;
import axoloti.ai.AiAgentProvider;
import axoloti.ai.MiniJson;
import axoloti.ai.PatcherApi;
import axoloti.ai.PatcherHttpApiServer;
import axoloti.object.AxoObject;
import axoloti.object.AxoObjectFile;
import axoloti.preferences.Preferences;
import java.io.BufferedReader;
import java.io.ByteArrayInputStream;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import org.simpleframework.xml.Serializer;
import org.simpleframework.xml.core.Persister;

/**
 * Unit and integration tests for the Akso AI Agent & Patcher API layer.
 */
public class AiApiTest {

    public static void main(String[] args) throws Exception {
        testMiniJson();
        testAiDetector();
        testAxoXmlGenerationAndDeserialization();
        testHttpApiServer();
        testPreferencesAiFields();
        System.out.println("ALL AI API TESTS PASSED");
    }

    private static void testMiniJson() {
        Map<String, Object> m = MiniJson.obj(
                "name", "osc_1",
                "x", Integer.valueOf(210),
                "ok", Boolean.TRUE,
                "nested", Arrays.asList("a", "b\"c", Integer.valueOf(42)));
        String json = MiniJson.stringify(m);
        Map<String, Object> parsed = MiniJson.parseObject(json);
        assertTrue("osc_1".equals(MiniJson.getString(parsed, "name", "")), "name mismatch");
        assertTrue(MiniJson.getInt(parsed, "x", 0) == 210, "x mismatch");
        assertTrue(MiniJson.getBoolean(parsed, "ok", false), "ok mismatch");
        List<Object> nested = MiniJson.asList(parsed.get("nested"));
        assertTrue(nested != null && nested.size() == 3 && "b\"c".equals(nested.get(1)), "nested mismatch");

        String fenced = "Here is your patch:\n```json\n{\"mode\":\"new_patch\",\"objects\":[{\"type\":\"osc/sine\"}]}\n```\nEnjoy!";
        String extracted = MiniJson.extractJsonObject(fenced);
        Map<String, Object> plan = MiniJson.parseObject(extracted);
        assertTrue("new_patch".equals(MiniJson.getString(plan, "mode", "")), "extractJsonObject failed");
        System.out.println("[PASS] MiniJson");
    }

    private static void testAiDetector() {
        List<AiAgentProvider> providers = AiAgentDetector.detectAll();
        assertTrue(providers != null && !providers.isEmpty(), "No providers returned");
        int detectedCount = 0;
        boolean seenUndetected = false;
        for (AiAgentProvider p : providers) {
            if (p.detected) {
                detectedCount++;
                assertTrue(!seenUndetected, "Detected providers must appear before undetected ones");
                System.out.println("  Detected AI: " + p);
            } else {
                seenUndetected = true;
            }
        }
        System.out.println("[PASS] AiAgentDetector (" + detectedCount + " detected / " + providers.size() + " total)");
    }

    private static void testAxoXmlGenerationAndDeserialization() throws Exception {
        Map<String, Object> spec = MiniJson.obj(
                "id", "ai/test_wavefolder",
                "category", "ai",
                "description", "Simple test wavefolder",
                "inlets", Arrays.asList(MiniJson.obj("name", "in", "type", "frac32buffer", "description", "audio in")),
                "outlets", Arrays.asList(MiniJson.obj("name", "out", "type", "frac32buffer", "description", "audio out")),
                "params", Arrays.asList(
                        MiniJson.obj("name", "drive", "type", "frac32.u.map", "description", "drive"),
                        MiniJson.obj("name", "stages", "type", "int32.hradio", "max", Integer.valueOf(4), "description", "stages")),
                "code_declaration", "int32_t state;",
                "code_init", "state = 0;",
                "code_srate", "outlet_out = __SSAT(inlet_in, 28);"
        );
        String xml = PatcherApi.buildAxoXmlFromSpec("test_wavefolder", spec);
        Serializer serializer = new Persister();
        AxoObjectFile objFile = serializer.read(AxoObjectFile.class,
                new ByteArrayInputStream(xml.getBytes(StandardCharsets.UTF_8)));
        assertTrue(objFile != null && objFile.objs != null && objFile.objs.size() == 1, "AxoObjectFile parse failed");
        AxoObject obj = (AxoObject) objFile.objs.get(0);
        assertTrue(obj.getInlets().size() == 1 && "in".equals(obj.getInlets().get(0).getName()), "inlet mismatch");
        assertTrue(obj.getOutlets().size() == 1 && "out".equals(obj.getOutlets().get(0).getName()), "outlet mismatch");
        assertTrue(obj.getParameters().size() == 2, "params mismatch");
        assertTrue(obj.getSRateCode().contains("outlet_out"), "srate code mismatch");
        System.out.println("[PASS] Custom .axo XML generation & SimpleXML deserialization");
    }

    private static void testHttpApiServer() throws Exception {
        int port = 18765;
        assertTrue(PatcherHttpApiServer.start(port), "Failed to start PatcherHttpApiServer");
        try {
            String statusJson = httpGet("http://127.0.0.1:" + port + "/api/status");
            Map<String, Object> status = MiniJson.parseObject(statusJson);
            assertTrue(MiniJson.getBoolean(status, "ok", false), "/api/status not ok");
            assertTrue(MiniJson.getInt(status, "port", 0) == port, "/api/status port mismatch");

            String patchesJson = httpGet("http://127.0.0.1:" + port + "/api/patches");
            Map<String, Object> patches = MiniJson.parseObject(patchesJson);
            assertTrue(MiniJson.getBoolean(patches, "ok", false), "/api/patches not ok");
            assertTrue(MiniJson.asList(patches.get("patches")) != null, "/api/patches list missing");
            System.out.println("[PASS] PatcherHttpApiServer (GET /api/status, GET /api/patches)");
        } finally {
            PatcherHttpApiServer.stop();
        }
    }

    private static void testPreferencesAiFields() {
        Preferences prefs = Preferences.getPreferences();
        String origProvider = prefs.getAiProviderId();
        int origPort = prefs.getAiApiServerPort();
        boolean origEnabled = prefs.isAiApiServerEnabled();

        prefs.setAiProviderId(AiAgentDetector.ID_CLI_CLAUDE);
        prefs.setAiApiServerPort(9123);
        prefs.setAiApiServerEnabled(false);

        assertTrue(AiAgentDetector.ID_CLI_CLAUDE.equals(prefs.getAiProviderId()), "provider getter mismatch");
        assertTrue(prefs.getAiApiServerPort() == 9123, "port getter mismatch");
        assertTrue(!prefs.isAiApiServerEnabled(), "enabled getter mismatch");

        // Restore in-memory state (do not savePrefs during unit test)
        prefs.setAiProviderId(origProvider);
        prefs.setAiApiServerPort(origPort);
        prefs.setAiApiServerEnabled(origEnabled);
        System.out.println("[PASS] Preferences AI fields");
    }

    private static String httpGet(String urlStr) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(urlStr).openConnection();
        conn.setRequestMethod("GET");
        conn.setConnectTimeout(3000);
        conn.setReadTimeout(3000);
        int code = conn.getResponseCode();
        assertTrue(code == 200, "Expected HTTP 200, got " + code);
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = br.readLine()) != null) {
                sb.append(line).append('\n');
            }
        } finally {
            conn.disconnect();
        }
        return sb.toString();
    }

    private static void assertTrue(boolean cond, String msg) {
        if (!cond) {
            throw new AssertionError("Test failed: " + msg);
        }
    }
}
