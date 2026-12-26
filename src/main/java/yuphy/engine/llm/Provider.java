// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import yuphy.engine.common.Lang;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Known OpenAI-compatible providers and the differences between them: address and headers. */
public final class Provider {
    /**
     * @param modelHint example of a model URI for the settings page
     * @param note what to know about this provider
     */
    public record Preset(String id, String label, String baseUrl, String modelHint, String note) {
        @Override
        public String label() {
            return Lang.pick(label);
        }

        @Override
        public String modelHint() {
            return Lang.pick(modelHint);
        }

        @Override
        public String note() {
            return Lang.pick(note);
        }
    }

    /** Local transport identifier. It is never an HTTP address or a key store entry. */
    public static final String CODEX = "codex://local";

    public static final String CODEX_DEFAULT = "default";

    public static final List<Preset> PRESETS =
            List.of(
                    new Preset(
                            "yandex",
                            "Yandex AI Studio",
                            "https://ai.api.cloud.yandex.net/v1",
                            "gpt://<folder_ID>/yandexgpt/latest",
                            Lang.both(
                                    "A model URI like gpt://&lt;folder ID&gt;/&lt;model&gt;. The"
                                            + " OpenAI-Project header with the folder ID is added"
                                            + " automatically.",
                                    "Model URI вида gpt://&lt;ID каталога&gt;/&lt;модель&gt;."
                                            + " Заголовок OpenAI-Project с ID каталога добавляется"
                                            + " сам.")),
                    new Preset("zai", "Z.ai (GLM)", "https://api.z.ai/api/paas/v4", "glm-5.4", ""),
                    new Preset(
                            "openai",
                            "OpenAI",
                            "https://api.openai.com/v1",
                            Lang.both(
                                    "model name from your OpenAI account",
                                    "имя модели из кабинета OpenAI"),
                            ""),
                    new Preset(
                            "codex",
                            "Codex CLI",
                            CODEX,
                            "default",
                            Lang.both(
                                    "Install Codex CLI and run codex login in a terminal. The IDE"
                                        + " uses your CLI sign-in. Checking sends a short request."
                                        + " Leave default to let Codex choose the model.",
                                    "Установите Codex CLI и выполните codex login в терминале. IDE"
                                        + " использует вход через CLI. Проверка отправит короткий"
                                        + " запрос. Оставьте default, чтобы Codex выбрал модель.")),
                    new Preset(
                            "openrouter",
                            "OpenRouter",
                            "https://openrouter.ai/api/v1",
                            "vendor/model",
                            ""),
                    new Preset(
                            "deepseek",
                            "DeepSeek",
                            "https://api.deepseek.com/v1",
                            Lang.both(
                                    "model name from the DeepSeek documentation",
                                    "имя модели из документации DeepSeek"),
                            ""),
                    new Preset(
                            "ollama",
                            Lang.both("Ollama (this computer)", "Ollama (этот компьютер)"),
                            "http://localhost:11434/v1",
                            Lang.both("name from ollama list", "имя из ollama list"),
                            Lang.both(
                                    "No key is needed. The context size is set in Ollama: its"
                                            + " default is too small for an agent.",
                                    "Ключ не нужен. Размер контекста задаётся на стороне Ollama:"
                                            + " значение по умолчанию мало для агента.")),
                    new Preset(
                            "lmstudio",
                            Lang.both("LM Studio (this computer)", "LM Studio (этот компьютер)"),
                            "http://localhost:1234/v1",
                            Lang.both("model name from LM Studio", "имя модели из LM Studio"),
                            Lang.both("No key is needed.", "Ключ не нужен.")),
                    new Preset(
                            "custom",
                            Lang.both("Other (OpenAI-compatible)", "Другой (OpenAI-compatible)"),
                            "",
                            Lang.both("model URI or name", "model URI или имя модели"),
                            Lang.both(
                                    "The address to which /chat/completions is added: vLLM,"
                                            + " LiteLLM, a corporate gateway and so on.",
                                    "Адрес, к которому добавляется /chat/completions: vLLM,"
                                            + " LiteLLM, корпоративный шлюз и так далее.")));

    private Provider() {}

    public static Preset preset(String id) {
        for (Preset p : PRESETS) if (p.id().equals(id)) return p;
        return PRESETS.get(PRESETS.size() - 1);
    }

    /** The preset an address belongs to ("custom" when it is not a known one). */
    public static Preset byUrl(String baseUrl) {
        String n = endpoint(baseUrl);
        if (n != null) {
            for (Preset p : PRESETS)
                if (!p.baseUrl().isEmpty() && p.baseUrl().equalsIgnoreCase(n)) return p;
        }
        return preset("custom");
    }

    /**
     * Cleans the address typed by the user: adds the scheme and drops the ending of a full endpoint
     * ("…/v1/chat/completions" → "…/v1"). Null when the text is not an http(s) address.
     */
    public static String normalize(String url) {
        if (url == null) return null;
        String s = url.trim();
        if (s.isEmpty()) return null;
        if (!s.contains("://")) s = (isLocalName(s) ? "http://" : "https://") + s;
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        for (String tail : List.of("/chat/completions", "/completions", "/responses", "/models")) {
            if (s.toLowerCase(Locale.ROOT).endsWith(tail)) {
                s = s.substring(0, s.length() - tail.length());
                break;
            }
        }
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        try {
            URI u = URI.create(s);
            String scheme = u.getScheme() == null ? "" : u.getScheme().toLowerCase(Locale.ROOT);
            if (!scheme.equals("http") && !scheme.equals("https")) return null;
            if (u.getHost() == null || u.getHost().isEmpty() || u.getRawUserInfo() != null)
                return null;
            return s;
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    public static String endpoint(String address) {
        return CODEX.equals(address) ? CODEX : normalize(address);
    }

    private static boolean isLocalName(String s) {
        String host = s.replaceFirst("[/:].*$", "").toLowerCase(Locale.ROOT);
        return host.equals("localhost")
                || host.startsWith("127.")
                || host.startsWith("10.")
                || host.startsWith("192.168.");
    }

    static String host(String baseUrl) {
        try {
            String h = URI.create(baseUrl).getHost();
            return h == null ? "" : h.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return "";
        }
    }

    static boolean isYandex(String baseUrl) {
        String h = host(baseUrl);
        return h.endsWith(".cloud.yandex.net") || h.endsWith(".yandex.cloud");
    }

    /**
     * "gpt://b1g0abc/yandexgpt/latest" → "b1g0abc"; null when the model is not a URI with a folder.
     */
    static String folder(String model) {
        if (model == null) return null;
        int i = model.indexOf("://");
        if (i < 0) return null;
        String rest = model.substring(i + 3);
        int slash = rest.indexOf('/');
        return slash > 0 ? rest.substring(0, slash) : null;
    }

    /**
     * Headers of a request. Yandex takes an API key as "Api-Key …" (an IAM token as "Bearer …") and
     * wants the folder in OpenAI-Project; Azure takes the key in "api-key"; the others use "Bearer
     * …". Lines from the settings ("Name: value", where {key} stands for the API key) replace the
     * built-in ones.
     */
    public static Map<String, String> headers(
            String baseUrl, String key, String model, String extra) {
        Map<String, String> h = new LinkedHashMap<>();
        String k = key == null ? "" : key.trim();
        boolean yandex = isYandex(baseUrl);
        if (!k.isEmpty()) {
            if (yandex) h.put("Authorization", (k.startsWith("t1.") ? "Bearer " : "Api-Key ") + k);
            else if (host(baseUrl).endsWith(".openai.azure.com")) h.put("api-key", k);
            else h.put("Authorization", "Bearer " + k);
        }
        if (yandex && folder(model) != null) h.put("OpenAI-Project", folder(model));
        if (extra != null) {
            for (String line : extra.split("\\R")) {
                int colon = line.indexOf(':');
                if (colon <= 0 || line.trim().startsWith("#")) continue;
                String name = line.substring(0, colon).trim();
                String value = line.substring(colon + 1).trim().replace("{key}", k);
                h.keySet().removeIf(n -> n.equalsIgnoreCase(name));
                if (!value.isEmpty()) h.put(name, value);
            }
        }
        return h;
    }

    /** True when the key would travel unencrypted to another computer. */
    public static boolean exposesKey(String baseUrl) {
        if (baseUrl == null || !baseUrl.toLowerCase(Locale.ROOT).startsWith("http://"))
            return false;
        String h = host(baseUrl);
        return !(h.equals("localhost") || h.startsWith("127.") || h.equals("[::1]"));
    }
}
