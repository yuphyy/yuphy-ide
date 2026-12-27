// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.llm;

import com.google.gson.JsonObject;

import yuphy.engine.api.CodexModel;
import yuphy.engine.common.Lang;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Levels of reasoning that a model accepts. Open models differ: GLM-5.4 and Kimi K3 know low, high
 * and max, gpt-oss low, medium and high, GLM-5.1 and Kimi K2.6 can only be switched on and off, and
 * a wrong value is an error for some of them. The table follows the documentation of the models'
 * authors and the models.dev database as of December 2026; a model is recognized by its name in any
 * spelling providers use.
 */
public final class Efforts {
    /** Turns reasoning off; for models without levels {@link #ON} turns it on. */
    public static final String OFF = "none";

    public static final String ON = "on";

    /** How reasoning is switched on and off when the model has no level "none". */
    enum Switch {
        /** Cannot be switched. */
        FIXED,
        /** reasoning_effort: "none". */
        LEVEL,
        /** thinking: {type: enabled | disabled} (DeepSeek, GLM, Kimi, MiMo, MiniMax). */
        THINKING,
        /** enable_thinking: true | false (Qwen). */
        ENABLE_THINKING,
        /** Only chat_template_kwargs of vLLM and SGLang. */
        TEMPLATE
    }

    /**
     * @param values what can be chosen, from the weakest to the strongest; empty when nothing can
     * @param standard what the model does when nothing is sent; empty when it is not known
     * @param known false for a model that is not in the table: it gets the usual low, medium, high
     */
    public record Levels(List<String> values, String standard, Switch by, boolean known) {}

    private static final Map<String, String> LABELS =
            Map.of(
                    OFF,
                    Lang.both("Off", "Выключено"),
                    ON,
                    Lang.both("On", "Включено"),
                    "minimal",
                    Lang.both("Minimal", "Минимальное"),
                    "low",
                    Lang.both("Low", "Низкое"),
                    "medium",
                    Lang.both("Medium", "Среднее"),
                    "high",
                    Lang.both("High", "Высокое"),
                    "xhigh",
                    Lang.both("Very high", "Очень высокое"),
                    "max",
                    Lang.both("Max", "Максимум"),
                    "ultra",
                    Lang.both("Ultra", "Ультра"));

    /** Every value the window may send. */
    static final List<String> ALL =
            List.of(OFF, ON, "minimal", "low", "medium", "high", "xhigh", "max", "ultra");

    private Efforts() {}

    public static String label(String value) {
        return Lang.pick(LABELS.getOrDefault(value, value));
    }

    /** "Авто" with the level the model uses then, when it is known. */
    public static String defaultLabel(Levels l) {
        if (l.values().isEmpty())
            return l.known()
                    ? Lang.t("Not adjustable", "Не настраивается")
                    : Lang.t("Auto", "Авто");
        return l.standard().isEmpty()
                ? Lang.t("Auto", "Авто")
                : Lang.t("Auto (", "Авто (") + label(l.standard()).toLowerCase(Locale.ROOT) + ")";
    }

    private static Levels levels(String standard, Switch by, String... values) {
        return new Levels(List.of(values), standard, by, true);
    }

    private static Levels toggle(Switch by) {
        return levels(ON, by, OFF, ON);
    }

    private static final Levels FIXED = levels("", Switch.FIXED);
    private static final Levels LOW_HIGH_MAX = levels("max", Switch.FIXED, "low", "high", "max");
    private static final Levels THINKING = toggle(Switch.THINKING);
    private static final Levels TEMPLATE = toggle(Switch.TEMPLATE);
    private static final Levels UNKNOWN =
            new Levels(List.of("low", "medium", "high"), "", Switch.FIXED, false);

    /**
     * Version after a family name: "glm-5.4", "glm-5-4", "GLM5p4" → 5.4; "glm-4-9b" → 4 (9b is the
     * size).
     */
    private static double version(String s, String family) {
        Matcher m =
                Pattern.compile(
                                family
                                        + "[-_ ]?v?(\\d)(?:[.p-](\\d)(?!\\d|\\.?\\d*b\\b))?(?!\\d|b\\b)")
                        .matcher(s);
        if (!m.find()) return -1;
        return Integer.parseInt(m.group(1))
                + (m.group(2) == null ? 0 : Integer.parseInt(m.group(2)) / 10.0);
    }

    private static boolean has(String s, String... parts) {
        for (String p : parts) if (s.contains(p)) return true;
        return false;
    }

    public static Levels of(String model, List<CodexModel> catalog) {
        for (CodexModel entry : catalog)
            if (entry.id().equals(model))
                return new Levels(entry.efforts(), entry.standard(), Switch.FIXED, true);
        return of(model);
    }

    public static Levels of(String model) {
        if (model == null || model.isBlank()) return UNKNOWN;
        String s = model.toLowerCase(Locale.ROOT).replace('_', '-').replace(' ', '-');
        if (hasLevelInName(s)) return FIXED;
        for (Map.Entry<Pattern, Function<String, Levels>> family : FAMILIES)
            if (family.getKey().matcher(s).find()) return family.getValue().apply(s);
        return UNKNOWN;
    }

    /** Some gateways put the level into the name: "glm-5.4:high". */
    private static boolean hasLevelInName(String s) {
        return s.matches(".*:(none|minimal|low|medium|high|xhigh|max)(-thinking)?")
                || s.matches(".*(glm|deepseek|kimi|qwen|gpt-oss|minimax).*-(low|high|xhigh)");
    }

    /** Families of models by what their names have; the first one that fits is taken. */
    private static final List<Map.Entry<Pattern, Function<String, Levels>>> FAMILIES =
            List.of(
                    family("glm", Efforts::glm),
                    family("deepseek", Efforts::deepSeek),
                    family("kimi", Efforts::kimi),
                    family("minimax", Efforts::miniMax),
                    family("gpt-oss", s -> levels("medium", Switch.FIXED, "low", "medium", "high")),
                    family("qwen|qwq", Efforts::qwen),
                    family("magistral", s -> FIXED),
                    family("mistral|ministral|devstral|codestral", Efforts::mistral),
                    family("nemotron", Efforts::nemotron),
                    family("gemma", Efforts::gemma),
                    family("mimo", s -> version(s, "mimo") >= 2.5 ? THINKING : FIXED),
                    family("(^|[/-])step-\\d", Efforts::step),
                    family("(^|[/-])(hy|hunyuan-?)[34]", Efforts::hunyuan),
                    family(
                            "muse-spark|muse-glimmer",
                            s -> levels("", Switch.FIXED, "low", "medium", "high", "xhigh")),
                    family("granite-4[.-]2", s -> levels("", Switch.LEVEL, OFF, "low", "high")),
                    family(
                            "openpangu-2",
                            s -> levels("", Switch.THINKING, OFF, "low", "high", "max")),
                    family("ling-3", s -> THINKING),
                    family("ring-2\\.6", s -> levels("high", Switch.FIXED, "high", "xhigh")),
                    family(
                            "inkling",
                            s ->
                                    levels(
                                            "",
                                            Switch.LEVEL,
                                            OFF,
                                            "minimal",
                                            "low",
                                            "medium",
                                            "high",
                                            "max")),
                    family("intellect-4", s -> LOW_HIGH_MAX),
                    family("laguna|longcat-2", s -> TEMPLATE),
                    family("llama|phi-4|starcoder|codellama|mixtral", s -> FIXED));

    private static Map.Entry<Pattern, Function<String, Levels>> family(
            String name, Function<String, Levels> levels) {
        return Map.entry(Pattern.compile(name), levels);
    }

    private static Levels glm(String s) {
        double v = version(s, "glm");
        if (v >= 5.3) return LOW_HIGH_MAX;
        if (v >= 5.2) return levels("max", Switch.THINKING, OFF, "high", "max");
        return v >= 4.5 ? THINKING : FIXED;
    }

    private static Levels deepSeek(String s) {
        if (has(s, "-r1", "reasoner", "prover", "coder", "ocr")) return FIXED;
        // "v32" is 3.2
        double v = version(s.replaceAll("v(\\d)(\\d)(?!\\d)", "v$1.$2"), "deepseek(?:-chat)?");
        if (v >= 4 || has(s, "deepseek-flash", "deepseek-pro"))
            return levels("high", Switch.THINKING, OFF, "low", "high", "max");
        return v >= 3.1 ? THINKING : FIXED;
    }

    private static Levels kimi(String s) {
        double v = version(s, "kimi-?k");
        if (v >= 3) return LOW_HIGH_MAX;
        // K2 does not reason, K2 Thinking and K2.7 Code always do
        return v >= 2.5 && v < 2.7 && !s.contains("code") ? THINKING : FIXED;
    }

    private static Levels miniMax(String s) {
        double v = version(s, "minimax-?m");
        if (v > 3) return levels("max", Switch.FIXED, "low", "medium", "high", "xhigh", "max");
        return v == 3 ? THINKING : FIXED;
    }

    private static Levels mistral(String s) {
        if (version(s, "mistral") >= 5) return levels("high", Switch.FIXED, "low", "high", "max");
        if (has(s, "large-4", "large-latest", "large-26"))
            return levels("high", Switch.FIXED, "low", "medium", "high");
        boolean medium = has(s, "medium-3.5", "medium-3-5", "medium-26", "medium-latest");
        boolean small = has(s, "small-26", "small-4", "small-latest");
        return medium || small ? levels(OFF, Switch.LEVEL, OFF, "high") : FIXED;
    }

    private static Levels nemotron(String s) {
        if (has(s, "3-ultra")) return levels("high", Switch.LEVEL, OFF, "medium", "high");
        if (has(s, "3.5-super", "3-5-super"))
            return levels("high", Switch.LEVEL, OFF, "low", "high");
        if (has(s, "3-super")) return levels("", Switch.LEVEL, OFF, "low", "medium");
        return version(s, "nemotron") >= 3 ? TEMPLATE : FIXED;
    }

    private static Levels gemma(String s) {
        return version(s, "gemma") >= 4 ? levels("", Switch.TEMPLATE, OFF, ON) : FIXED;
    }

    private static Levels step(String s) {
        return has(s, "step-3.5", "step-3-5")
                ? levels("", Switch.FIXED, "low", "high")
                : levels("", Switch.FIXED, "low", "medium", "high");
    }

    private static Levels hunyuan(String s) {
        return s.matches(".*(hy|hunyuan-?)3.*")
                ? levels("", Switch.LEVEL, OFF, "low", "high")
                : levels("", Switch.LEVEL, OFF, "high");
    }

    private static Levels qwen(String s) {
        double v = version(s, "qwen");
        if (v >= 4) return levels("high", Switch.LEVEL, OFF, "low", "high", "xhigh");
        if (v >= 3.8) {
            // the largest open model always reasons, the others can also be switched off
            return s.contains("2.4t") || s.contains("flash-next")
                    ? levels("xhigh", Switch.FIXED, "low", "medium", "xhigh")
                    : levels("xhigh", Switch.ENABLE_THINKING, OFF, "low", "medium", "xhigh");
        }
        if (v >= 3.5) return toggle(Switch.ENABLE_THINKING);
        // Qwen3: "thinking" always reasons, "instruct" and "coder" never do, the first hybrid
        // models can do both
        if (v >= 3 && !has(s, "thinking", "instruct", "coder", "2507", "next", "omni"))
            return toggle(Switch.ENABLE_THINKING);
        return FIXED;
    }

    /** The first of the wishes that the model accepts; empty means "send nothing". */
    public static String pick(String model, String... wishes) {
        return pick(model, List.of(), wishes);
    }

    public static String pick(String model, List<CodexModel> catalog, String... wishes) {
        List<String> ok = of(model, catalog).values();
        for (String w : wishes) if (w != null && ok.contains(w)) return w;
        return "";
    }

    // ------------------------------------------------------------- request --

    /**
     * Servers of the models' authors know only their own field; others may need the one of vLLM as
     * well.
     */
    private static boolean authors(String host) {
        for (String h :
                List.of(
                        "deepseek.com",
                        "z.ai",
                        "bigmodel.cn",
                        "moonshot.ai",
                        "moonshot.cn",
                        "kimi.com",
                        "kimi.ai",
                        "xiaomimimo.com",
                        "minimax.io",
                        "minimaxi.com",
                        "minimax.cn",
                        "aliyuncs.com")) {
            if (host.equals(h) || host.endsWith("." + h)) return true;
        }
        return false;
    }

    /**
     * Puts the chosen level into a request. {@code plain} leaves out the vLLM field after a
     * refusal.
     */
    static void apply(
            JsonObject request, String baseUrl, String model, String effort, boolean plain) {
        if (effort == null || effort.isEmpty()) return;
        Levels l = of(model);
        boolean off = effort.equals(OFF), on = effort.equals(ON);
        if (!off && !on || l.by() == Switch.LEVEL) {
            request.addProperty("reasoning_effort", on ? "high" : effort);
            return;
        }
        String host = Provider.host(baseUrl);
        if (host.endsWith("openrouter.ai")) {
            JsonObject r = new JsonObject();
            r.addProperty("enabled", on);
            request.add("reasoning", r);
            return;
        }
        if (l.by() == Switch.THINKING) {
            JsonObject t = new JsonObject();
            t.addProperty("type", on ? "enabled" : "disabled");
            request.add("thinking", t);
        } else if (l.by() == Switch.ENABLE_THINKING) {
            request.addProperty("enable_thinking", on);
        }
        if (l.by() == Switch.TEMPLATE || !plain && !authors(host)) {
            JsonObject k = new JsonObject();
            k.addProperty("enable_thinking", on);
            if (l.by() == Switch.THINKING)
                k.addProperty("thinking", on); // the name in DeepSeek's and Kimi's templates
            request.add("chat_template_kwargs", k);
        }
    }

    /** True when the request carries any field added by {@link #apply}. */
    static boolean present(JsonObject request) {
        for (String f :
                List.of(
                        "reasoning_effort",
                        "thinking",
                        "enable_thinking",
                        "reasoning",
                        "chat_template_kwargs")) if (request.has(f)) return true;
        return false;
    }

    /**
     * A level as the chat shows it; an empty value leaves the choice to the model or to the
     * settings.
     */
    public record Choice(String value, String label) {}

    public static List<Choice> choices(String model, String fromSettings) {
        return choices(model, fromSettings, List.of());
    }

    public static List<Choice> choices(
            String model, String fromSettings, List<CodexModel> catalog) {
        Levels l = of(model, catalog);
        List<Choice> out = new ArrayList<>();
        out.add(
                new Choice(
                        "",
                        l.values().contains(fromSettings) ? label(fromSettings) : defaultLabel(l)));
        for (String v : l.values()) out.add(new Choice(v, label(v)));
        return out;
    }
}
