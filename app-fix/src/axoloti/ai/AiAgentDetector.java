package axoloti.ai;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Automatically detects AI agents installed on the host machine:
 * - Local CLI agents (Claude Code, Gemini CLI, Codex CLI, OpenCode, Ollama, Aider)
 * - Running local LLM HTTP servers (Ollama, LM Studio, Jan, llama.cpp / OpenAI-compatible)
 * - Cloud HTTP APIs (Anthropic, Google Gemini, OpenAI, Custom OpenAI-compatible)
 */
public final class AiAgentDetector {

    public static final String ID_CLI_CLAUDE = "cli:claude";
    public static final String ID_CLI_GEMINI = "cli:gemini";
    public static final String ID_CLI_CODEX = "cli:codex";
    public static final String ID_CLI_OPENCODE = "cli:opencode";
    public static final String ID_CLI_OLLAMA = "cli:ollama";
    public static final String ID_CLI_AIDER = "cli:aider";

    public static final String ID_LOCAL_OLLAMA = "local:ollama";
    public static final String ID_LOCAL_LMSTUDIO = "local:lmstudio";
    public static final String ID_LOCAL_JAN = "local:jan";
    public static final String ID_LOCAL_LLAMACPP = "local:llamacpp";

    public static final String ID_CLOUD_ANTHROPIC = "cloud:anthropic";
    public static final String ID_CLOUD_GEMINI = "cloud:gemini";
    public static final String ID_CLOUD_OPENAI = "cloud:openai";
    public static final String ID_CLOUD_CUSTOM = "cloud:custom";

    private static volatile List<AiAgentProvider> cachedProviders;

    private AiAgentDetector() {
    }

    public static List<AiAgentProvider> getCachedOrDetect() {
        List<AiAgentProvider> c = cachedProviders;
        if (c != null) {
            return c;
        }
        return detectAll();
    }

    /**
     * Scans local binaries, running local LLM servers, and cloud API keys.
     * Detected providers are placed first so the user immediately sees what is ready to use.
     */
    public static List<AiAgentProvider> detectAll() {
        List<AiAgentProvider> detected = new ArrayList<>();
        List<AiAgentProvider> available = new ArrayList<>();

        List<String> searchDirs = buildSearchDirs();

        // 1. CLI agents
        addCli(detected, available, searchDirs,
                ID_CLI_CLAUDE, "Claude Code CLI", "claude",
                "", Arrays.asList("", "sonnet", "opus", "haiku"));

        addCli(detected, available, searchDirs,
                ID_CLI_GEMINI, "Gemini CLI", "gemini",
                "", Arrays.asList("", "gemini-2.5-pro", "gemini-2.5-flash"));

        addCli(detected, available, searchDirs,
                ID_CLI_CODEX, "OpenAI Codex CLI", "codex",
                "", Arrays.asList("", "gpt-5", "o3"));

        addCli(detected, available, searchDirs,
                ID_CLI_OPENCODE, "OpenCode CLI", "opencode",
                "", Collections.singletonList(""));

        addCli(detected, available, searchDirs,
                ID_CLI_AIDER, "Aider CLI", "aider",
                "", Collections.singletonList(""));

        // 2. Local HTTP servers (fast loopback probe)
        detectOllama(detected, available, searchDirs);
        detectOpenAiLocal(detected, available, ID_LOCAL_LMSTUDIO, "LM Studio (Local)", "http://127.0.0.1:1234/v1");
        detectOpenAiLocal(detected, available, ID_LOCAL_JAN, "Jan AI (Local)", "http://127.0.0.1:1337/v1");
        detectOpenAiLocal(detected, available, ID_LOCAL_LLAMACPP, "llama.cpp Server (Local)", "http://127.0.0.1:8080/v1");

        // 3. Cloud HTTP APIs
        addCloud(detected, available,
                ID_CLOUD_ANTHROPIC, "Anthropic Claude API",
                "https://api.anthropic.com/v1/messages",
                "claude-sonnet-4-20250514",
                Arrays.asList("claude-sonnet-4-20250514", "claude-opus-4-20250514", "claude-3-7-sonnet-latest"),
                "ANTHROPIC_API_KEY");

        addCloud(detected, available,
                ID_CLOUD_GEMINI, "Google Gemini API",
                "https://generativelanguage.googleapis.com/v1beta",
                "gemini-2.5-flash",
                Arrays.asList("gemini-2.5-flash", "gemini-2.5-pro", "gemini-2.0-flash"),
                "GEMINI_API_KEY", "GOOGLE_API_KEY");

        addCloud(detected, available,
                ID_CLOUD_OPENAI, "OpenAI API",
                "https://api.openai.com/v1/chat/completions",
                "gpt-4.1",
                Arrays.asList("gpt-4.1", "gpt-4.1-mini", "gpt-4o", "o3-mini"),
                "OPENAI_API_KEY");

        addCloud(detected, available,
                ID_CLOUD_CUSTOM, "Custom OpenAI-Compatible API",
                "https://openrouter.ai/api/v1/chat/completions",
                "anthropic/claude-sonnet-4",
                Arrays.asList("anthropic/claude-sonnet-4", "google/gemini-2.5-flash", "openai/gpt-4.1"),
                "OPENROUTER_API_KEY");

        List<AiAgentProvider> all = new ArrayList<>(detected.size() + available.size());
        all.addAll(detected);
        all.addAll(available);
        cachedProviders = Collections.unmodifiableList(all);
        return cachedProviders;
    }

    public static AiAgentProvider findById(List<AiAgentProvider> list, String id) {
        if (list == null || id == null || id.isEmpty()) {
            return null;
        }
        for (AiAgentProvider p : list) {
            if (id.equals(p.id)) {
                return p;
            }
        }
        return null;
    }

    public static AiAgentProvider findBestDefault(List<AiAgentProvider> list) {
        if (list == null || list.isEmpty()) {
            return null;
        }
        for (AiAgentProvider p : list) {
            if (p.detected) {
                return p;
            }
        }
        return list.get(0);
    }

    /**
     * Builds an enriched PATH string so CLI agents launched from a macOS .app bundle
     * can find node, python, homebrew binaries, etc.
     */
    public static String buildEnrichedPath() {
        List<String> dirs = buildSearchDirs();
        StringBuilder sb = new StringBuilder();
        for (String d : dirs) {
            if (sb.length() > 0) {
                sb.append(File.pathSeparator);
            }
            sb.append(d);
        }
        return sb.toString();
    }

    private static List<String> buildSearchDirs() {
        Set<String> dirs = new LinkedHashSet<>();
        String envPath = System.getenv("PATH");
        if (envPath != null && !envPath.isEmpty()) {
            for (String p : envPath.split(File.pathSeparator)) {
                if (!p.isEmpty()) {
                    dirs.add(p);
                }
            }
        }
        String home = System.getProperty("user.home", "");
        String[] extras = new String[]{
            "/opt/homebrew/bin",
            "/opt/homebrew/sbin",
            "/usr/local/bin",
            "/usr/local/sbin",
            "/opt/local/bin",
            home + "/.local/bin",
            home + "/.npm-global/bin",
            home + "/.yarn/bin",
            home + "/.pnpm",
            home + "/.cargo/bin",
            home + "/go/bin",
            home + "/bin",
            "/usr/bin",
            "/bin",
            "/usr/sbin",
            "/sbin"
        };
        for (String e : extras) {
            if (e != null && !e.isEmpty() && new File(e).isDirectory()) {
                dirs.add(e);
            }
        }
        // NVM node installations on macOS/Linux
        File nvmVersions = new File(home, ".nvm/versions/node");
        if (nvmVersions.isDirectory()) {
            File[] vers = nvmVersions.listFiles();
            if (vers != null) {
                Arrays.sort(vers);
                for (int i = vers.length - 1; i >= 0; i--) {
                    File bin = new File(vers[i], "bin");
                    if (bin.isDirectory()) {
                        dirs.add(bin.getAbsolutePath());
                    }
                }
            }
        }
        return new ArrayList<>(dirs);
    }

    public static String findExecutable(String name, List<String> dirs) {
        for (String dir : dirs) {
            File f = new File(dir, name);
            if (f.isFile() && f.canExecute()) {
                return f.getAbsolutePath();
            }
        }
        return null;
    }

    private static void addCli(
            List<AiAgentProvider> detected,
            List<AiAgentProvider> available,
            List<String> dirs,
            String id,
            String displayName,
            String binaryName,
            String defaultModel,
            List<String> models) {
        String path = findExecutable(binaryName, dirs);
        if (path != null) {
            detected.add(new AiAgentProvider(
                    id, displayName, AiAgentProvider.Kind.CLI,
                    path, defaultModel, models, true, path, ""));
        } else {
            available.add(new AiAgentProvider(
                    id, displayName, AiAgentProvider.Kind.CLI,
                    binaryName, defaultModel, models, false, "not installed", ""));
        }
    }

    private static void detectOllama(
            List<AiAgentProvider> detected,
            List<AiAgentProvider> available,
            List<String> dirs) {
        String baseUrl = "http://127.0.0.1:11434";
        List<String> models = probeOllamaModels(baseUrl);
        if (models != null) {
            String defModel = models.isEmpty() ? "llama3.2" : models.get(0);
            String note = models.isEmpty() ? "running" : ("running, " + models.size() + " model" + (models.size() > 1 ? "s" : ""));
            detected.add(new AiAgentProvider(
                    ID_LOCAL_OLLAMA, "Ollama (Local)", AiAgentProvider.Kind.LOCAL_HTTP,
                    baseUrl, defModel, models, true, note, ""));
            return;
        }
        String bin = findExecutable("ollama", dirs);
        if (bin != null) {
            detected.add(new AiAgentProvider(
                    ID_LOCAL_OLLAMA, "Ollama (Local)", AiAgentProvider.Kind.LOCAL_HTTP,
                    baseUrl, "llama3.2", Arrays.asList("llama3.2", "qwen2.5-coder", "mistral"),
                    true, "installed, server stopped", ""));
        } else {
            available.add(new AiAgentProvider(
                    ID_LOCAL_OLLAMA, "Ollama (Local)", AiAgentProvider.Kind.LOCAL_HTTP,
                    baseUrl, "llama3.2", Arrays.asList("llama3.2", "qwen2.5-coder", "mistral"),
                    false, "not detected", ""));
        }
    }

    private static void detectOpenAiLocal(
            List<AiAgentProvider> detected,
            List<AiAgentProvider> available,
            String id,
            String displayName,
            String baseUrl) {
        List<String> models = probeOpenAiModels(baseUrl);
        if (models != null) {
            String defModel = models.isEmpty() ? "local-model" : models.get(0);
            String note = models.isEmpty() ? "running" : ("running, " + models.size() + " model" + (models.size() > 1 ? "s" : ""));
            detected.add(new AiAgentProvider(
                    id, displayName, AiAgentProvider.Kind.LOCAL_HTTP,
                    baseUrl, defModel, models, true, note, ""));
        } else {
            available.add(new AiAgentProvider(
                    id, displayName, AiAgentProvider.Kind.LOCAL_HTTP,
                    baseUrl, "", Collections.<String>emptyList(), false, "not running", ""));
        }
    }

    private static void addCloud(
            List<AiAgentProvider> detected,
            List<AiAgentProvider> available,
            String id,
            String displayName,
            String url,
            String defaultModel,
            List<String> models,
            String... envKeys) {
        String foundEnv = null;
        for (String k : envKeys) {
            String v = System.getenv(k);
            if (v != null && !v.trim().isEmpty()) {
                foundEnv = k;
                break;
            }
        }
        String primaryEnv = envKeys.length > 0 ? envKeys[0] : "";
        if (foundEnv != null) {
            detected.add(new AiAgentProvider(
                    id, displayName, AiAgentProvider.Kind.CLOUD_HTTP,
                    url, defaultModel, models, true, "key in $" + foundEnv, foundEnv));
        } else {
            available.add(new AiAgentProvider(
                    id, displayName, AiAgentProvider.Kind.CLOUD_HTTP,
                    url, defaultModel, models, false, "API key required", primaryEnv));
        }
    }

    private static List<String> probeOllamaModels(String baseUrl) {
        String body = httpGetQuick(baseUrl + "/api/tags", 350);
        if (body == null) {
            return null;
        }
        List<String> out = new ArrayList<>();
        try {
            Map<String, Object> root = MiniJson.parseObject(body);
            List<Object> models = root != null ? MiniJson.asList(root.get("models")) : null;
            if (models != null) {
                for (Object o : models) {
                    Map<String, Object> m = MiniJson.asMap(o);
                    String name = MiniJson.getString(m, "name", null);
                    if (name != null && !name.isEmpty()) {
                        out.add(name);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static List<String> probeOpenAiModels(String baseUrl) {
        String url = baseUrl.endsWith("/") ? baseUrl + "models" : baseUrl + "/models";
        String body = httpGetQuick(url, 350);
        if (body == null) {
            return null;
        }
        List<String> out = new ArrayList<>();
        try {
            Map<String, Object> root = MiniJson.parseObject(body);
            List<Object> data = root != null ? MiniJson.asList(root.get("data")) : null;
            if (data != null) {
                for (Object o : data) {
                    Map<String, Object> m = MiniJson.asMap(o);
                    String id = MiniJson.getString(m, "id", null);
                    if (id != null && !id.isEmpty()) {
                        out.add(id);
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return out;
    }

    private static String httpGetQuick(String urlStr, int timeoutMs) {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(timeoutMs);
            conn.setReadTimeout(timeoutMs);
            int code = conn.getResponseCode();
            if (code >= 200 && code < 300) {
                StringBuilder sb = new StringBuilder();
                try (BufferedReader br = new BufferedReader(
                        new InputStreamReader(conn.getInputStream(), StandardCharsets.UTF_8))) {
                    String line;
                    while ((line = br.readLine()) != null) {
                        sb.append(line).append('\n');
                    }
                }
                return sb.toString();
            }
        } catch (Exception ignored) {
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
        return null;
    }
}
