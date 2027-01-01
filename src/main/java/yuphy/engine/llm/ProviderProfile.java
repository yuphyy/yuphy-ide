// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import yuphy.engine.api.AgentConfig;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.EnumMap;
import java.util.HexFormat;
import java.util.Map;
import java.util.Objects;

/** A local snapshot. No credentials, client, conversation or access grant. */
public record ProviderProfile(
        Identity identity, int contextTokens, int outputTokens, Map<Feature, Evidence> features) {
    public enum Protocol {
        CHAT_COMPLETIONS,
        CODEX_CLI,
        BB,
        RESPONSES
    }

    public enum Feature {
        TEXT,
        VISION,
        PDF,
        PDF_GRAPHICS,
        WORD,
        WORD_GRAPHICS,
        SLIDES,
        SLIDE_GRAPHICS,
        SHEETS,
        SHEET_ROWS,
        AUDIO,
        VIDEO,
        TOOLS,
        STRUCTURED_OUTPUT,
        STREAMING,
        REASONING,
        SCOPED_WRITE,
        VERIFIED_RESULT,
        COMPLETION,
        COUNT_SENDS
    }

    public enum Support {
        YES,
        NO,
        UNKNOWN
    }

    public enum Source {
        ADAPTER,
        SETTINGS,
        CATALOG,
        DOCUMENTATION,
        EXCHANGE,
        UNKNOWN
    }

    /** Endpoint and options are opaque revisions: query strings can contain credentials. */
    public record Identity(
            String connection,
            String endpointRevision,
            Protocol protocol,
            String adapterVersion,
            String model,
            String effort,
            String optionsRevision) {
        public Identity {
            if (connection == null
                    || endpointRevision.isBlank()
                    || protocol == null
                    || adapterVersion.isBlank()
                    || !Models.valid(model)
                    || effort == null
                    || optionsRevision.isBlank()) throw new IllegalArgumentException();
        }

        public boolean delegated() {
            return "default".equalsIgnoreCase(model) || "auto".equalsIgnoreCase(model);
        }
    }

    /** Both halves are required. A catalogue is only a declaration. */
    public record Evidence(Support adapter, Support model, Source source, String revision) {
        public Evidence {
            Objects.requireNonNull(adapter);
            Objects.requireNonNull(model);
            Objects.requireNonNull(source);
            if (revision.isBlank()) throw new IllegalArgumentException();
        }

        public Support effective() {
            if (adapter == Support.NO || model == Support.NO) return Support.NO;
            if (adapter != Support.YES
                    || model != Support.YES
                    || source == Source.CATALOG
                    || source == Source.UNKNOWN) return Support.UNKNOWN;
            return Support.YES;
        }
    }

    public ProviderProfile {
        Objects.requireNonNull(identity);
        if (contextTokens < 0 || outputTokens < 0) throw new IllegalArgumentException();
        features = Map.copyOf(features);
    }

    public boolean matches(Endpoint endpoint) {
        return identity.equals(identityOf(endpoint))
                && (endpoint.contextTokens() == 0 || endpoint.contextTokens() == contextTokens);
    }

    public Support support(Feature feature) {
        Evidence fact = features.get(feature);
        return fact == null ? Support.UNKNOWN : fact.effective();
    }

    public boolean supports(Feature feature) {
        return support(feature) == Support.YES;
    }

    public static Identity identityOf(Endpoint endpoint) {
        boolean cli = Provider.CODEX.equals(endpoint.baseUrl());
        boolean responses = endpoint.responses().enabled();
        return new Identity(
                endpoint.connectionId(),
                revision(endpoint.baseUrl()),
                cli
                        ? Protocol.CODEX_CLI
                        : responses ? Protocol.RESPONSES : Protocol.CHAT_COMPLETIONS,
                cli ? "codex-exec/1" : responses ? "responses/1" : "chat-completions/1",
                endpoint.model(),
                Objects.requireNonNullElse(endpoint.effort(), ""),
                revision(
                        endpoint.contextTokens()
                                + ":"
                                + endpoint.vision()
                                + ":"
                                + endpoint.maxTokens()
                                + ":"
                                + revision(endpoint.extraHeaders())
                                + ":"
                                + endpoint.extraParams()
                                + (responses ? ":" + endpoint.responses() : "")));
    }

    public static String revision(String value) {
        try {
            return HexFormat.of()
                    .formatHex(
                            MessageDigest.getInstance("SHA-256")
                                    .digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    /** Recompute on selection. Settings express what the user enabled, not a live access check. */
    public static ProviderProfile describe(AgentConfig config, Endpoint endpoint) {
        Identity id = identityOf(endpoint);
        boolean cli = id.protocol() == Protocol.CODEX_CLI;
        String version = id.adapterVersion();
        var facts = new EnumMap<Feature, Evidence>(Feature.class);
        Evidence absent = new Evidence(Support.NO, Support.UNKNOWN, Source.ADAPTER, version);
        for (Feature feature : Feature.values()) facts.put(feature, absent);
        facts.put(Feature.TEXT, new Evidence(Support.YES, Support.YES, Source.SETTINGS, version));
        if (!cli && config.vision())
            facts.put(
                    Feature.VISION,
                    new Evidence(Support.YES, Support.YES, Source.SETTINGS, version));
        if (id.protocol() == Protocol.RESPONSES && endpoint.responses().pdf(id.model())) {
            var allowed = new Evidence(Support.YES, Support.YES, Source.SETTINGS, version);
            facts.put(Feature.PDF, allowed);
            if (endpoint.responses().graphics()) facts.put(Feature.PDF_GRAPHICS, allowed);
        }
        var unknown = new Evidence(Support.YES, Support.UNKNOWN, Source.ADAPTER, version);
        facts.put(Feature.TOOLS, unknown);
        facts.put(
                Feature.REASONING,
                cli
                        ? new Evidence(Support.YES, Support.UNKNOWN, Source.CATALOG, version)
                        : unknown);
        facts.put(Feature.COMPLETION, unknown);
        if (!cli) {
            facts.put(Feature.STREAMING, unknown);
            facts.put(
                    Feature.COUNT_SENDS,
                    new Evidence(Support.YES, Support.YES, Source.ADAPTER, version));
        }
        return new ProviderProfile(id, config.contextTokens(), endpoint.maxTokens(), facts);
    }
}
