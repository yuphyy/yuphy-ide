// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.llm.AnswerListener;
import yuphy.engine.llm.ChatMessage;
import yuphy.engine.llm.Endpoint;
import yuphy.engine.llm.LlmClient;
import yuphy.engine.llm.LlmException;
import yuphy.engine.llm.MaterialRoute.Mode;
import yuphy.engine.llm.ModelReply;
import yuphy.engine.llm.ProviderProfile;
import yuphy.engine.llm.ProviderProfile.Feature;
import yuphy.engine.llm.RequestBudget;
import yuphy.engine.skill.AnalysisSkill;

import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

/** A single, non-resumable preview. Only the caller has the key and controls final dispatch. */
public final class OneModel {
    /** Zero attempts selects the chat limit, or one transmission for simple assisted text. */
    public record Options(
            Mode mode,
            int steps,
            int attempts,
            boolean tools,
            boolean fallback,
            boolean once,
            boolean strictNetwork,
            boolean json) {}

    public record Cost(long bytes, int input, int output, int reserve, int window) {}

    private final ProviderProfile profile;
    private final List<AnalysisSource> files;
    private final Options options;
    private final Cancel cancel;
    private final BooleanSupplier current;
    private final AtomicBoolean started = new AtomicBoolean();
    private final RequestBudget budget;
    private final Usage usage;
    private final int limit, images, imageBytes;
    private final double ratio;
    private final Cost cost;
    private final AnalysisInput input;
    private final AnalysisSkill skill;
    private final AnswerEvidence evidence;
    private volatile CheckedAnswer checked;

    public CheckedAnswer checked() {
        return checked;
    }

    public EvidencePlan.Format format() {
        return evidence.format();
    }

    /** During a metadata-only Read request the UI can show progress, never a draft answer. */
    public boolean awaitingRead() {
        return input.included().isEmpty();
    }

    public boolean calculated() {
        return files.stream().anyMatch(f -> f.calculation != null);
    }

    public boolean strict() {
        return evidence.strict();
    }

    private final boolean tools;
    private int steps;
    private boolean adapted, corrected;
    private Set<String> submitted = Set.of(), acknowledged = Set.of();

    public OneModel(
            ProviderProfile profile,
            Endpoint preview,
            List<AnalysisSource> files,
            String question,
            Options options,
            BooleanSupplier current,
            Cancel cancel)
            throws LlmException {
        this(profile, preview, files, question, options, current, cancel, null);
    }

    public OneModel(
            ProviderProfile profile,
            Endpoint preview,
            List<AnalysisSource> files,
            String question,
            Options options,
            BooleanSupplier current,
            Cancel cancel,
            AnalysisSkill skill)
            throws LlmException {
        this.skill = skill;
        this.profile = profile;
        this.options = options;
        this.files = List.copyOf(files);
        this.cancel = cancel;
        this.current = current;
        this.usage = new Usage(profile.contextTokens());
        RequestBudget.verifyOptions(preview);
        if (!profile.matches(preview) || !profile.supports(Feature.TEXT)) throw stale();
        if (files.isEmpty() || question.isBlank())
            throw config(
                    Lang.t(
                            "Select evidence and ask a question.",
                            "Выберите данные и задайте вопрос."));
        if (options.steps < 1 || options.attempts < 0) throw narrow();
        boolean cli = profile.identity().protocol() == ProviderProfile.Protocol.CODEX_CLI;
        if ((options.strictNetwork || options.once) && !profile.supports(Feature.COUNT_SENDS))
            throw config(
                    Lang.t(
                            "CLI cannot guarantee a network limit.",
                            "CLI не гарантирует число сетевых запросов."));
        int assisted = 0, pictures = 0, encoded = 0;
        long selected = 0;
        boolean simple = true;
        for (var file : files) {
            if (!file.owner().equals(files.getFirst().owner())) throw stale();
            if (file.originalPdf()
                    && files.stream().filter(f -> file.version().equals(f.version())).count() > 1)
                throw config(
                        Lang.t(
                                "Select the original PDF only once.",
                                "Выберите оригинал PDF только один раз."));
            if (file.mode() != Mode.ASSISTED) simple = false;
            else if (!file.code()) assisted += file.bytes();
            selected += file.bytes();
            if (file.image()) {
                pictures++;
                encoded += file.data().length();
            }
        }
        if (assisted > 65536 || !AnalysisWindow.space(selected)) throw narrow();
        images = pictures;
        imageBytes = encoded;
        ratio = AnalysisWindow.ratio(profile.identity());
        int attempts = options.attempts == 0 ? (simple ? 1 : options.steps) : options.attempts;
        limit =
                options.once || files.stream().anyMatch(AnalysisSource::originalPdf)
                        ? 1
                        : Math.min(attempts, options.steps);
        budget = RequestBudget.planned(profile, limit, Long.MAX_VALUE, this::valid);
        check();
        evidence = new AnswerEvidence(this.files, question, options.json);
        input =
                new AnalysisInput(
                        this.files,
                        Secrecy.mask(question),
                        options.json,
                        evidence,
                        skill == null ? "" : skill.text());
        tools =
                !strict()
                        && options.tools
                        && !cli
                        && !input.schema.isEmpty()
                        && budget.canOfferTools();
        // The direct body is also the lower bound for a complete round of read receipts.
        var full = measure(preview, input.start(false), null);
        cost = tools ? measure(preview, input.start(true), input.schema) : full;
        for (var file : this.files) if (!file.bind(question)) throw stale();
    }

    public RequestBudget budget() {
        return budget;
    }

    public int limit() {
        return limit;
    }

    public int steps() {
        return steps;
    }

    public Cost cost() {
        return cost;
    }

    public boolean tools() {
        return tools;
    }

    public boolean adapted() {
        return adapted;
    }

    public boolean corrected() {
        return corrected;
    }

    public Long tokens() {
        return usage.reported();
    }

    public int inputTokens() {
        return usage.input();
    }

    public int outputTokens() {
        return usage.output();
    }

    public boolean partialUsage() {
        return usage.partial() || steps != budget.httpAttempts() + budget.launches();
    }

    public boolean submitted(int index) {
        return submitted.contains("S" + (index + 1));
    }

    public boolean acknowledged(int index) {
        return acknowledged.contains("S" + (index + 1));
    }

    private boolean valid() {
        cancel.check();
        return current.getAsBoolean()
                && (skill == null
                        || skill.current()
                                && files.getFirst().owner().project().equals(skill.ref().project())
                                && files.getFirst().owner().role().equals(skill.ref().role()))
                && files.stream().allMatch(f -> f.valid(profile, options.mode, cancel))
                && current.getAsBoolean();
    }

    private void check() throws LlmException {
        if (!valid()) throw stale();
    }

    private Cost measure(Endpoint endpoint, List<JsonObject> messages, JsonArray schema)
            throws LlmException {
        cancel.check();
        long bytes = LlmClient.preparedBytes(endpoint, messages, schema, true, budget);
        int output =
                endpoint.maxTokens() > 0
                        ? endpoint.maxTokens()
                        : Math.min(4096, Math.max(512, profile.contextTokens() / 8));
        int reserve = 384 + (profile.identity().effort().isBlank() ? 0 : 512);
        long estimate =
                (long) Math.ceil(Math.max(0, bytes - imageBytes) * ratio)
                        + (long) images * History.IMAGE_TOKENS;
        var window = new AnalysisWindow(profile.contextTokens(), 0, 0, output, reserve, 0);
        if (!AnalysisWindow.space(bytes) || estimate < 1 || estimate > window.available())
            throw narrow();
        return new Cost(bytes, (int) estimate, output, reserve, profile.contextTokens());
    }

    public String run(LlmClient client, Endpoint keyed, AnswerListener listener)
            throws LlmException {
        if (!started.compareAndSet(false, true) || !profile.matches(keyed)) throw stale();
        try {
            return execute(client, keyed, listener);
        } finally {
            budget.forgetContinuation();
        }
    }

    private String execute(LlmClient client, Endpoint keyed, AnswerListener listener)
            throws LlmException {
        boolean offer = tools;
        List<JsonObject> messages = input.start(offer);
        while (true) {
            check();
            JsonArray schema = offer ? input.schema : null;
            Cost price = measure(keyed, messages, schema);
            int before = budget.remaining();
            if (before < 1 || steps >= options.steps) throw narrow();
            ModelReply answer;
            var stream = new AnalysisStream(keyed.key(), listener, options.json);
            try {
                answer =
                        client.request(
                                keyed,
                                messages,
                                schema,
                                strict() ? strictListener(price.output) : stream,
                                cancel,
                                budget);
            } catch (LlmException error) {
                if (!strict() && !offer && error.kind() == LlmException.Kind.NETWORK)
                    stream.interrupted();
                if (budget.remaining() != before) submitted = input.included();
                if (!offer
                        || steps != 0
                        || !error.refusedToolsField()
                        || !options.fallback
                        || options.mode != Mode.AUTO
                        || budget.remaining() < 1
                        || adapted) throw error;
                adapted = true;
                listener.dropped(
                        Lang.t(
                                "Read was refused. Using the approved text.",
                                "Провайдер отклонил Read. Используем согласованный текст."));
                offer = false;
                messages = input.start(false);
                continue;
            }
            steps++;
            usage.add(answer);
            submitted = input.included();
            check();
            if (answer.promptReported)
                AnalysisWindow.observe(
                        profile.identity(),
                        (int) (price.bytes - imageBytes),
                        answer.promptTokens - images * History.IMAGE_TOKENS);
            if (strict()
                    && (answer.incompleteCalls
                            || !answer.calls.isEmpty()
                            || !answer.finish.equals("stop")
                            || answer.text.isBlank()
                            || answer.text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                                    > outputBytes(price.output))) throw AnswerEvidence.invalid();
            if (answer.incompleteCalls || answer.cutOff()) throw AnalysisInput.invalid();
            if (!answer.calls.isEmpty()) {
                if (!offer || !budget.canContinue()) throw AnalysisInput.invalid();
                acknowledged = submitted;
                var receipts = input.receipts(answer);
                messages.addAll(receipts);
                offer = budget.canOfferTools();
                // No model-specified operation is run. Stage only previously authorized bytes.
                var next = measure(keyed, messages, offer ? input.schema : null);
                if (!budget.canReport(Math.max(0, next.bytes - price.bytes))) throw narrow();
                continue;
            }
            if (!answer.finish.equals("stop") || answer.text.isBlank())
                throw AnalysisInput.invalid();
            acknowledged = submitted;
            String result =
                    strict() ? Secrecy.mask(answer.text, keyed.key()) : stream.finish(answer.text);
            cancel.check();
            if (acknowledged.isEmpty() || result.isBlank()) throw AnalysisInput.invalid();
            if (strict() || !options.json || Json.uniqueObject(result)) {
                var verified = evidence.verify(result, acknowledged).masked(keyed.key());
                check();
                checked = verified;
                return strict() || calculated() ? checked.text() : result;
            }
            if (corrected || budget.remaining() < 1) throw AnalysisInput.invalid();
            corrected = true;
            offer = false;
            messages.add(ChatMessage.of("user", "Correct the format. Give only a JSON object."));
        }
    }

    private static int outputBytes(int tokens) {
        return (int) Math.min(65536L, tokens * 8L);
    }

    private static AnswerListener strictListener(int output) {
        return new AnswerListener() {
            @Override
            public int strictBytes() {
                return outputBytes(output);
            }
        };
    }

    private static LlmException config(String message) {
        return new LlmException(LlmException.Kind.CONFIG, message);
    }

    private static LlmException narrow() {
        return config(
                Lang.t(
                        "Not enough room. Narrow the range or ask a shorter question. Splitting"
                                + " requires another send.",
                        "Недостаточно места. Сузьте диапазон или сократите вопрос. Разбиение"
                                + " потребует ещё одной отправки."));
    }

    private static LlmException stale() {
        return config(
                Lang.t(
                        "The selection or permissions changed. Preview again.",
                        "Выбор или доступ изменились. Обновите предпросмотр."));
    }
}
