package axoloti.ai;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Descriptor for an AI agent provider (local CLI, local HTTP LLM server, or cloud HTTP API).
 */
public final class AiAgentProvider {

    public enum Kind {
        CLI,
        LOCAL_HTTP,
        CLOUD_HTTP
    }

    public final String id;
    public final String name;
    public final Kind kind;
    public final String executableOrUrl;
    public final String defaultModel;
    public final List<String> availableModels;
    public final boolean detected;
    public final String statusNote;
    public final String envApiKeyName;

    public AiAgentProvider(
            String id,
            String name,
            Kind kind,
            String executableOrUrl,
            String defaultModel,
            List<String> availableModels,
            boolean detected,
            String statusNote,
            String envApiKeyName) {
        this.id = id;
        this.name = name;
        this.kind = kind;
        this.executableOrUrl = executableOrUrl != null ? executableOrUrl : "";
        this.defaultModel = defaultModel != null ? defaultModel : "";
        this.availableModels = availableModels != null
                ? Collections.unmodifiableList(new ArrayList<>(availableModels))
                : Collections.<String>emptyList();
        this.detected = detected;
        this.statusNote = statusNote != null ? statusNote : "";
        this.envApiKeyName = envApiKeyName != null ? envApiKeyName : "";
    }

    public boolean requiresApiKey() {
        return kind == Kind.CLOUD_HTTP;
    }

    @Override
    public String toString() {
        String badge = detected ? "\u2713 " : "   ";
        if (!statusNote.isEmpty()) {
            return badge + name + " (" + statusNote + ")";
        }
        return badge + name;
    }

    @Override
    public boolean equals(Object obj) {
        if (this == obj) {
            return true;
        }
        if (!(obj instanceof AiAgentProvider)) {
            return false;
        }
        AiAgentProvider other = (AiAgentProvider) obj;
        return id != null && id.equals(other.id);
    }

    @Override
    public int hashCode() {
        return id != null ? id.hashCode() : 0;
    }
}
