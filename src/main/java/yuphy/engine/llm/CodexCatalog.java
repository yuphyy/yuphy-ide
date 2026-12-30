// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonPrimitive;
import com.google.gson.Strictness;

import yuphy.engine.api.CodexModel;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.process.ProcessLauncher;

import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;

/** The official CLI prints a JSON catalog without starting a conversation. */
public final class CodexCatalog {
    private static final Gson STRICT = new GsonBuilder().setStrictness(Strictness.STRICT).create();
    private static final Duration STATUS_TIMEOUT = Duration.ofSeconds(5);
    private static final Duration CATALOG_TIMEOUT = Duration.ofSeconds(20);
    private static final int MAX_MODELS = 500;

    private CodexCatalog() {}

    public static List<CodexModel> load(ProcessLauncher launcher, Cancel cancel)
            throws LlmException {
        return load(launcher, cancel, () -> {});
    }

    public static List<CodexModel> load(ProcessLauncher launcher, Cancel cancel, Runnable signedIn)
            throws LlmException {
        cancel.check();
        return CodexCli.inFolder(dir -> {
            // Even a signed-out CLI can return a bundled catalog.
            int status =
                    CodexCli.run(
                                    launcher,
                                    dir,
                                    List.of("codex", "login", "status"),
                                    null,
                                    STATUS_TIMEOUT,
                                    cancel)
                            .code();
            if (status == 2) throw unsupported();
            if (status != 0)
                throw new LlmException(
                        LlmException.Kind.AUTH,
                        Lang.t(
                                "Sign in with codex login in a terminal, then load the models"
                                        + " again.",
                                "Выполните codex login в терминале и загрузите модели ещё раз."));
            cancel.check();
            signedIn.run();
            var result =
                    CodexCli.run(
                            launcher,
                            dir,
                            List.of(
                                    "codex",
                                    "debug",
                                    "models",
                                    "-c",
                                    "analytics.enabled=false",
                                    "-c",
                                    "check_for_update_on_startup=false"),
                            "",
                            CATALOG_TIMEOUT,
                            cancel);
            if (result.code() == 2) throw unsupported();
            if (result.code() != 0) throw CodexProtocol.failure(result.errors());
            List<CodexModel> models = parse(result.output());
            cancel.check();
            return models;
        });
    }

    // The raw catalog also contains hidden models, instructions and tool settings.
    static List<CodexModel> parse(String output) throws LlmException {
        JsonObject root;
        try {
            root = STRICT.fromJson(output, JsonObject.class);
        } catch (JsonParseException e) {
            throw unsupported();
        }
        if (root == null || !(root.get("models") instanceof JsonArray models)) throw unsupported();
        var visible = new LinkedHashMap<String, CodexModel>();
        for (JsonElement entry : models) {
            if (!(entry instanceof JsonObject model) || !"list".equals(text(model, "visibility")))
                continue;
            String id = text(model, "slug");
            if (!validId(id) || visible.containsKey(id)) continue;
            String label = text(model, "display_name").strip();
            if (!validLabel(label)) label = id;
            var efforts = new LinkedHashSet<String>();
            if (model.get("supported_reasoning_levels") instanceof JsonArray levels)
                for (JsonElement level : levels) {
                    if (!(level instanceof JsonObject option)) continue;
                    String effort = text(option, "effort");
                    if (CodexCli.validEffort(effort)) efforts.add(effort);
                }
            String standard = text(model, "default_reasoning_level");
            visible.put(
                    id,
                    new CodexModel(
                            id,
                            label,
                            List.copyOf(efforts),
                            efforts.contains(standard) ? standard : ""));
            if (visible.size() > MAX_MODELS) throw unsupported();
        }
        if (visible.isEmpty())
            throw new LlmException(
                    LlmException.Kind.NOT_FOUND,
                    Lang.t(
                            "Codex CLI returned no visible models. Keep default or enter a model"
                                    + " ID.",
                            "Codex CLI не вернул видимых моделей. Оставьте default или введите ID"
                                    + " модели."));
        return List.copyOf(visible.values());
    }

    /** A typed spelling may match one slug. Never guess between distinct case-sensitive IDs. */
    public static CodexModel find(String id, List<CodexModel> catalog) {
        if (!CodexCli.validModel(id)) return null;
        CodexModel candidate = null;
        boolean ambiguous = false;
        for (var entry : catalog) {
            if (entry.id().equals(id)) return entry;
            if (entry.id().equalsIgnoreCase(id)) {
                if (candidate != null) ambiguous = true;
                candidate = entry;
            }
        }
        return ambiguous ? null : candidate;
    }

    public static boolean accepts(String id, List<CodexModel> catalog, String effort) {
        if (effort == null || effort.isBlank()) return true;
        if (Provider.CODEX_DEFAULT.equals(id) || !CodexCli.validEffort(effort)) return false;
        var entry = find(id, catalog);
        return entry == null || entry.efforts().contains(effort);
    }

    public static List<Efforts.Choice> choices(
            String id, List<CodexModel> catalog, String inherited) {
        if (Provider.CODEX_DEFAULT.equals(id) || id.isBlank())
            return List.of(new Efforts.Choice("", Lang.t("Auto", "Авто")));
        var entry = find(id, catalog);
        if (entry != null) {
            var options = Efforts.choices(id, "", catalog);
            if (entry.efforts().contains(inherited))
                options.set(0, new Efforts.Choice("", inheritedLabel(inherited)));
            return options;
        }
        // An unknown manual ID has no advertised capabilities. Label raw CLI overrides as such.
        var options = new java.util.ArrayList<Efforts.Choice>();
        String selected =
                inherited.isBlank() || !accepts(id, catalog, inherited)
                        ? Lang.t("Auto", "Авто")
                        : inheritedLabel(inherited);
        options.add(new Efforts.Choice("", selected));
        for (String value : Efforts.ALL)
            if (CodexCli.validEffort(value))
                options.add(
                        new Efforts.Choice(
                                value, Lang.t("Manual · ", "Вручную · ") + Efforts.label(value)));
        return List.copyOf(options);
    }

    private static String inheritedLabel(String value) {
        return Lang.t("Inherit · ", "По настройкам · ") + Efforts.label(value);
    }

    public static boolean validId(String id) {
        return CodexCli.validModel(id)
                && !Provider.CODEX_DEFAULT.equals(id)
                && !Secrecy.hasSecret(id);
    }

    private static boolean validLabel(String label) {
        return label != null
                && !label.isBlank()
                && label.matches("[\\p{L}\\p{M}\\p{N} ._()+·-]{1,100}")
                && !Secrecy.hasSecret(label);
    }

    /** A broken optional catalog must never prevent reading the rest of the settings. */
    public static boolean validCache(JsonElement value) {
        if (!(value instanceof JsonArray array) || array.size() > MAX_MODELS) return false;
        var ids = new LinkedHashSet<String>();
        try {
            for (CodexModel model : STRICT.fromJson(array, CodexModel[].class)) {
                if (model == null
                        || !validId(model.id())
                        || !ids.add(model.id())
                        || !validLabel(model.label())
                        || model.efforts() == null
                        || !model.efforts().stream().allMatch(CodexCli::validEffort)
                        || model.standard() == null
                        || !model.standard().isEmpty()
                                && !model.efforts().contains(model.standard())) return false;
            }
            return true;
        } catch (JsonParseException e) {
            return false;
        }
    }

    private static String text(JsonObject object, String key) {
        return object.get(key) instanceof JsonPrimitive value && value.isString()
                ? value.getAsString()
                : "";
    }

    private static LlmException unsupported() {
        return new LlmException(
                LlmException.Kind.CONFIG,
                Lang.t(
                        "Cannot read the Codex CLI model list. Update @openai/codex or enter a"
                                + " model ID.",
                        "Не удалось прочитать список моделей Codex CLI. Обновите @openai/codex или"
                                + " введите ID модели."));
    }
}
