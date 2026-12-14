package axoloti.ai;

import axoloti.preferences.Preferences;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Unified AI agent client supporting:
 * - Local CLI agents (claude, gemini, codex, opencode, aider)
 * - Local HTTP LLM servers (Ollama, LM Studio, Jan, llama.cpp)
 * - Cloud HTTP APIs (Anthropic Claude, Google Gemini, OpenAI, Custom OpenAI-compatible)
 */
public final class AiAgentClient {

    private static final int CLI_TIMEOUT_SECONDS = 180;
    private static final int HTTP_CONNECT_TIMEOUT_MS = 10000;
    private static final int HTTP_READ_TIMEOUT_MS = 120000;

    private AiAgentClient() {
    }

    public static final class Config {
        public final String providerId;
        public final String model;
        public final String endpoint;
        public final String apiKey;

        public Config(String providerId, String model, String endpoint, String apiKey) {
            this.providerId = providerId != null ? providerId.trim() : "";
            this.model = model != null ? model.trim() : "";
            this.endpoint = endpoint != null ? endpoint.trim() : "";
            this.apiKey = apiKey != null ? apiKey.trim() : "";
        }

        public static Config fromPreferences() {
            Preferences p = Preferences.getPreferences();
            String pid = p.getAiProviderId();
            if (pid == null || pid.isEmpty()) {
                AiAgentProvider best = AiAgentDetector.findBestDefault(AiAgentDetector.getCachedOrDetect());
                pid = best != null ? best.id : AiAgentDetector.ID_CLI_CLAUDE;
            }
            return new Config(pid, p.getAiModel(), p.getAiEndpoint(), p.getAiApiKey());
        }
    }

    public static String sendPrompt(String systemPrompt, String userPrompt) throws IOException {
        return sendPrompt(Config.fromPreferences(), systemPrompt, userPrompt);
    }

    public static String sendPrompt(Config cfg, String systemPrompt, String userPrompt) throws IOException {
        if (cfg == null || cfg.providerId.isEmpty()) {
            throw new IOException("No AI agent configured. Open File > Preferences to select an AI agent.");
        }
        String pid = cfg.providerId;
        if (pid.startsWith("cli:")) {
            return invokeCli(cfg, systemPrompt, userPrompt);
        } else if (AiAgentDetector.ID_LOCAL_OLLAMA.equals(pid)) {
            return invokeOllamaHttp(cfg, systemPrompt, userPrompt);
        } else if (AiAgentDetector.ID_CLOUD_ANTHROPIC.equals(pid)) {
            return invokeAnthropicHttp(cfg, systemPrompt, userPrompt);
        } else if (AiAgentDetector.ID_CLOUD_GEMINI.equals(pid)) {
            return invokeGeminiHttp(cfg, systemPrompt, userPrompt);
        } else {
            // OpenAI, LM Studio, Jan, llama.cpp, Custom OpenAI-compatible
            return invokeOpenAiCompatHttp(cfg, systemPrompt, userPrompt);
        }
    }

    public static String testConnection(Config cfg) throws IOException {
        long t0 = System.currentTimeMillis();
        String reply = sendPrompt(cfg,
                "You are a connectivity test. Reply with exactly: OK",
                "Reply with OK");
        long elapsed = System.currentTimeMillis() - t0;
        String trimmed = reply != null ? reply.trim() : "";
        if (trimmed.length() > 120) {
            trimmed = trimmed.substring(0, 120) + "...";
        }
        return "Connected (" + elapsed + " ms): " + trimmed;
    }

    // ---- CLI invocation ----

    private static String invokeCli(Config cfg, String systemPrompt, String userPrompt) throws IOException {
        String exe = resolveExecutable(cfg);
        String combinedPrompt = (systemPrompt != null && !systemPrompt.isEmpty())
                ? systemPrompt + "\n\n=== USER REQUEST ===\n" + userPrompt
                : userPrompt;

        List<String> cmd = new ArrayList<>();
        boolean passViaStdin = false;

        if (AiAgentDetector.ID_CLI_CLAUDE.equals(cfg.providerId)) {
            cmd.add(exe);
            cmd.add("-p");
            cmd.add("--output-format");
            cmd.add("text");
            if (!cfg.model.isEmpty()) {
                cmd.add("--model");
                cmd.add(cfg.model);
            }
            if (systemPrompt != null && !systemPrompt.isEmpty()) {
                cmd.add("--append-system-prompt");
                cmd.add(systemPrompt);
                combinedPrompt = userPrompt;
            }
            passViaStdin = true;
        } else if (AiAgentDetector.ID_CLI_GEMINI.equals(cfg.providerId)) {
            cmd.add(exe);
            if (!cfg.model.isEmpty()) {
                cmd.add("-m");
                cmd.add(cfg.model);
            }
            cmd.add("-p");
            cmd.add(combinedPrompt);
        } else if (AiAgentDetector.ID_CLI_CODEX.equals(cfg.providerId)) {
            cmd.add(exe);
            cmd.add("exec");
            if (!cfg.model.isEmpty()) {
                cmd.add("-m");
                cmd.add(cfg.model);
            }
            cmd.add(combinedPrompt);
        } else if (AiAgentDetector.ID_CLI_OPENCODE.equals(cfg.providerId)) {
            cmd.add(exe);
            cmd.add("run");
            if (!cfg.model.isEmpty()) {
                cmd.add("-m");
                cmd.add(cfg.model);
            }
            cmd.add(combinedPrompt);
        } else if (AiAgentDetector.ID_CLI_AIDER.equals(cfg.providerId)) {
            cmd.add(exe);
            cmd.add("--message");
            cmd.add(combinedPrompt);
            cmd.add("--no-auto-commits");
            cmd.add("--yes");
            if (!cfg.model.isEmpty()) {
                cmd.add("--model");
                cmd.add(cfg.model);
            }
        } else {
            cmd.add(exe);
            cmd.add(combinedPrompt);
        }

        ProcessBuilder pb = new ProcessBuilder(cmd);
        Map<String, String> env = pb.environment();
        env.put("PATH", AiAgentDetector.buildEnrichedPath());
        env.put("NO_COLOR", "1");
        pb.redirectErrorStream(false);

        Process proc = pb.start();
        if (passViaStdin) {
            try (OutputStream os = proc.getOutputStream()) {
                os.write(combinedPrompt.getBytes(StandardCharsets.UTF_8));
                os.flush();
            }
        } else {
            proc.getOutputStream().close();
        }

        final StringBuilder stdout = new StringBuilder();
        final StringBuilder stderr = new StringBuilder();
        Thread tOut = readStreamAsync(proc.getInputStream(), stdout);
        Thread tErr = readStreamAsync(proc.getErrorStream(), stderr);

        boolean finished;
        try {
            finished = proc.waitFor(CLI_TIMEOUT_SECONDS, TimeUnit.SECONDS);
        } catch (InterruptedException ie) {
            proc.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new IOException("AI CLI request interrupted");
        }
        if (!finished) {
            proc.destroyForcibly();
            throw new IOException("AI CLI timed out after " + CLI_TIMEOUT_SECONDS + "s");
        }
        try {
            tOut.join(2000);
            tErr.join(2000);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }

        int exit = proc.exitValue();
        String outStr = stdout.toString().trim();
        if (exit != 0 && outStr.isEmpty()) {
            String errStr = stderr.toString().trim();
            throw new IOException("AI CLI exited with code " + exit
                    + (errStr.isEmpty() ? "" : ": " + truncate(errStr, 400)));
        }
        if (outStr.isEmpty()) {
            throw new IOException("AI CLI returned empty output"
                    + (stderr.length() > 0 ? ": " + truncate(stderr.toString().trim(), 300) : ""));
        }
        return outStr;
    }

    private static String resolveExecutable(Config cfg) throws IOException {
        if (!cfg.endpoint.isEmpty()) {
            return cfg.endpoint;
        }
        AiAgentProvider found = AiAgentDetector.findById(AiAgentDetector.getCachedOrDetect(), cfg.providerId);
        if (found != null && !found.executableOrUrl.isEmpty()) {
            return found.executableOrUrl;
        }
        String name = cfg.providerId.substring("cli:".length());
        throw new IOException("Executable not found for " + name + ". Check Preferences > AI Agent.");
    }

    private static Thread readStreamAsync(final InputStream is, final StringBuilder target) {
        Thread t = new Thread(() -> {
            try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
                char[] buf = new char[2048];
                int n;
                while ((n = br.read(buf)) != -1) {
                    target.append(buf, 0, n);
                }
            } catch (IOException ignored) {
            }
        }, "AiCliReader");
        t.setDaemon(true);
        t.start();
        return t;
    }

    // ---- Local Ollama HTTP ----

    private static String invokeOllamaHttp(Config cfg, String systemPrompt, String userPrompt) throws IOException {
        String base = cfg.endpoint.isEmpty() ? "http://127.0.0.1:11434" : stripTrailingSlash(cfg.endpoint);
        String url = base.endsWith("/api/chat") ? base : base + "/api/chat";
        String model = cfg.model.isEmpty() ? "llama3.2" : cfg.model;

        List<Object> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isEmpty()) {
            messages.add(MiniJson.obj("role", "system", "content", systemPrompt));
        }
        messages.add(MiniJson.obj("role", "user", "content", userPrompt));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("stream", Boolean.FALSE);
        body.put("messages", messages);

        Map<String, String> headers = new LinkedHashMap<>();
        String resp = httpPostJson(url, headers, MiniJson.stringify(body));
        Map<String, Object> parsed = MiniJson.parseObject(resp);
        Map<String, Object> msg = parsed != null ? MiniJson.asMap(parsed.get("message")) : null;
        String content = MiniJson.getString(msg, "content", null);
        if (content == null) {
            throw new IOException("Unexpected Ollama response: " + truncate(resp, 300));
        }
        return content;
    }

    // ---- Anthropic Claude HTTP ----

    private static String invokeAnthropicHttp(Config cfg, String systemPrompt, String userPrompt) throws IOException {
        String url = cfg.endpoint.isEmpty() ? "https://api.anthropic.com/v1/messages" : cfg.endpoint;
        String model = cfg.model.isEmpty() ? "claude-sonnet-4-20250514" : cfg.model;
        String apiKey = resolveApiKey(cfg, "ANTHROPIC_API_KEY");
        if (apiKey.isEmpty()) {
            throw new IOException("Anthropic API key is missing. Set it in Preferences or ANTHROPIC_API_KEY.");
        }

        List<Object> messages = new ArrayList<>();
        messages.add(MiniJson.obj("role", "user", "content", userPrompt));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("max_tokens", Integer.valueOf(8192));
        if (systemPrompt != null && !systemPrompt.isEmpty()) {
            body.put("system", systemPrompt);
        }
        body.put("messages", messages);

        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("x-api-key", apiKey);
        headers.put("anthropic-version", "2023-06-01");

        String resp = httpPostJson(url, headers, MiniJson.stringify(body));
        Map<String, Object> parsed = MiniJson.parseObject(resp);
        List<Object> content = parsed != null ? MiniJson.asList(parsed.get("content")) : null;
        if (content != null && !content.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (Object item : content) {
                Map<String, Object> block = MiniJson.asMap(item);
                String text = MiniJson.getString(block, "text", null);
                if (text != null) {
                    sb.append(text);
                }
            }
            if (sb.length() > 0) {
                return sb.toString();
            }
        }
        throw new IOException("Unexpected Anthropic response: " + truncate(resp, 300));
    }

    // ---- Google Gemini HTTP ----

    private static String invokeGeminiHttp(Config cfg, String systemPrompt, String userPrompt) throws IOException {
        String base = cfg.endpoint.isEmpty()
                ? "https://generativelanguage.googleapis.com/v1beta"
                : stripTrailingSlash(cfg.endpoint);
        String model = cfg.model.isEmpty() ? "gemini-2.5-flash" : cfg.model;
        String apiKey = resolveApiKey(cfg, "GEMINI_API_KEY", "GOOGLE_API_KEY");
        if (apiKey.isEmpty()) {
            throw new IOException("Gemini API key is missing. Set it in Preferences or GEMINI_API_KEY.");
        }

        String url = base.contains(":generateContent")
                ? base
                : base + "/models/" + model + ":generateContent";

        List<Object> userParts = new ArrayList<>();
        userParts.add(MiniJson.obj("text", userPrompt));
        List<Object> contents = new ArrayList<>();
        contents.add(MiniJson.obj("role", "user", "parts", userParts));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("contents", contents);
        if (systemPrompt != null && !systemPrompt.isEmpty()) {
            List<Object> sysParts = new ArrayList<>();
            sysParts.add(MiniJson.obj("text", systemPrompt));
            body.put("systemInstruction", MiniJson.obj("parts", sysParts));
        }

        Map<String, String> headers = new LinkedHashMap<>();
        headers.put("x-goog-api-key", apiKey);

        String resp = httpPostJson(url, headers, MiniJson.stringify(body));
        Map<String, Object> parsed = MiniJson.parseObject(resp);
        List<Object> candidates = parsed != null ? MiniJson.asList(parsed.get("candidates")) : null;
        if (candidates != null && !candidates.isEmpty()) {
            Map<String, Object> c0 = MiniJson.asMap(candidates.get(0));
            Map<String, Object> content = c0 != null ? MiniJson.asMap(c0.get("content")) : null;
            List<Object> parts = content != null ? MiniJson.asList(content.get("parts")) : null;
            if (parts != null && !parts.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (Object part : parts) {
                    Map<String, Object> pm = MiniJson.asMap(part);
                    String text = MiniJson.getString(pm, "text", null);
                    if (text != null) {
                        sb.append(text);
                    }
                }
                if (sb.length() > 0) {
                    return sb.toString();
                }
            }
        }
        throw new IOException("Unexpected Gemini response: " + truncate(resp, 300));
    }

    // ---- OpenAI & OpenAI-compatible HTTP (LM Studio, Jan, llama.cpp, OpenRouter, etc.) ----

    private static String invokeOpenAiCompatHttp(Config cfg, String systemPrompt, String userPrompt) throws IOException {
        String url = cfg.endpoint;
        if (url.isEmpty()) {
            AiAgentProvider found = AiAgentDetector.findById(AiAgentDetector.getCachedOrDetect(), cfg.providerId);
            url = found != null ? found.executableOrUrl : "https://api.openai.com/v1/chat/completions";
        }
        if (!url.endsWith("/chat/completions")) {
            url = stripTrailingSlash(url) + "/chat/completions";
        }
        String model = cfg.model;
        if (model.isEmpty()) {
            AiAgentProvider found = AiAgentDetector.findById(AiAgentDetector.getCachedOrDetect(), cfg.providerId);
            model = (found != null && !found.defaultModel.isEmpty()) ? found.defaultModel : "gpt-4.1";
        }

        List<Object> messages = new ArrayList<>();
        if (systemPrompt != null && !systemPrompt.isEmpty()) {
            messages.add(MiniJson.obj("role", "system", "content", systemPrompt));
        }
        messages.add(MiniJson.obj("role", "user", "content", userPrompt));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", messages);

        Map<String, String> headers = new LinkedHashMap<>();
        boolean isCloud = cfg.providerId.startsWith("cloud:");
        String apiKey = resolveApiKey(cfg, "OPENAI_API_KEY", "OPENROUTER_API_KEY");
        if (!apiKey.isEmpty()) {
            headers.put("Authorization", "Bearer " + apiKey);
        } else if (isCloud) {
            throw new IOException("API key is missing. Set it in Preferences > AI Agent.");
        }

        String resp = httpPostJson(url, headers, MiniJson.stringify(body));
        Map<String, Object> parsed = MiniJson.parseObject(resp);
        List<Object> choices = parsed != null ? MiniJson.asList(parsed.get("choices")) : null;
        if (choices != null && !choices.isEmpty()) {
            Map<String, Object> c0 = MiniJson.asMap(choices.get(0));
            Map<String, Object> msg = c0 != null ? MiniJson.asMap(c0.get("message")) : null;
            String content = MiniJson.getString(msg, "content", null);
            if (content != null) {
                return content;
            }
        }
        throw new IOException("Unexpected OpenAI-compatible response: " + truncate(resp, 300));
    }

    private static String resolveApiKey(Config cfg, String... envNames) {
        if (cfg.apiKey != null && !cfg.apiKey.isEmpty()) {
            return cfg.apiKey;
        }
        for (String env : envNames) {
            String v = System.getenv(env);
            if (v != null && !v.trim().isEmpty()) {
                return v.trim();
            }
        }
        return "";
    }

    private static String httpPostJson(String urlStr, Map<String, String> headers, String jsonBody) throws IOException {
        HttpURLConnection conn = null;
        try {
            URL url = new URL(urlStr);
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(HTTP_CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(HTTP_READ_TIMEOUT_MS);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            conn.setRequestProperty("Accept", "application/json");
            for (Map.Entry<String, String> h : headers.entrySet()) {
                conn.setRequestProperty(h.getKey(), h.getValue());
            }
            byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(bytes);
                os.flush();
            }
            int code = conn.getResponseCode();
            InputStream stream = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            String resp = readAll(stream);
            if (code < 200 || code >= 300) {
                throw new IOException("HTTP " + code + " from " + urlStr + ": " + truncate(resp, 400));
            }
            return resp;
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    private static String readAll(InputStream is) throws IOException {
        if (is == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader br = new BufferedReader(new InputStreamReader(is, StandardCharsets.UTF_8))) {
            char[] buf = new char[2048];
            int n;
            while ((n = br.read(buf)) != -1) {
                sb.append(buf, 0, n);
            }
        }
        return sb.toString();
    }

    private static String stripTrailingSlash(String s) {
        while (s.endsWith("/")) {
            s = s.substring(0, s.length() - 1);
        }
        return s;
    }

    private static String truncate(String s, int max) {
        if (s == null) {
            return "";
        }
        return s.length() <= max ? s : s.substring(0, max) + "...";
    }
}
