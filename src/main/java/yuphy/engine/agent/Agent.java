// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import yuphy.engine.api.Access;
import yuphy.engine.api.CapabilityPolicy;
import yuphy.engine.api.CapabilityPolicy.Effect;
import yuphy.engine.api.ProjectInfo;
import yuphy.engine.api.Role;
import yuphy.engine.api.TeamSetup;
import yuphy.engine.change.FileJournal;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.document.Documents;
import yuphy.engine.llm.Endpoint;
import yuphy.engine.llm.LlmException;
import yuphy.engine.llm.ModelReply;
import yuphy.engine.llm.ToolCall;
import yuphy.engine.mcp.McpOffers;
import yuphy.engine.skill.Skill;
import yuphy.engine.skill.Skills;
import yuphy.engine.tool.Tool;
import yuphy.engine.tool.ToolArguments;
import yuphy.engine.tool.ToolContext;
import yuphy.engine.tool.ToolResult;
import yuphy.engine.tool.Toolbox;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;

/** The agent: asks the model, carries out its calls and asks again until the work is done. */
public final class Agent {
    private static final int MAX_EMPTY_ANSWERS = 2;

    private final AnswerContext context;
    private final ProjectInfo project;

    /** Set for an agent that works for another one. */
    private final Role role;

    private final History history;
    private final List<Skill> skills;
    private final ToolContext work;
    private final Toolbox tools;
    private final Progress progress;
    private final Conversation conversation;
    private final ToolCalls calls;
    private final OpenedSkills openedSkills;
    private final MemoryProposals proposals;
    private Team team;
    private Supplier<String> guidance = () -> null;

    public void steerFrom(Supplier<String> guidance) {
        this.guidance = guidance;
    }

    /** The model has said something to this question. */
    private boolean answered;

    /** The agent of a chat. */
    public Agent(AnswerContext context) {
        this(context, null, History.load(context.chatDir()));
    }

    /** An agent that works for another one and keeps a conversation of its own. */
    Agent(AnswerContext context, Role role, History history) {
        this.context = context;
        this.project = context.project();
        this.role = role;
        this.history = history;
        this.skills =
                CapabilityPolicy.current(context.host(), project).mode()
                                        == CapabilityPolicy.Mode.ANALYSIS
                                || !context.host()
                                        .taskBrief(role != null && role.reviews())
                                        .isEmpty()
                        ? java.util.List.of()
                        : Skills.enabled(
                                context.host().skillsDir(), context.config().disabledSkills());
        this.work =
                new ToolContext(
                        context.host(),
                        project,
                        context.config(),
                        context.chatDir(),
                        role != null && !role.works(),
                        context.cancel());
        this.tools =
                new Toolbox(work, skills, text -> Secrecy.mask(text, context.endpoint().key()));
        this.progress = new Progress(context.events());
        this.conversation =
                new Conversation(
                        context, history, progress, role == null, role != null && role.reviews());
        this.calls = new ToolCalls(context, tools, history.permissions(), progress);
        this.openedSkills = new OpenedSkills(skills, context.config(), history, progress);
        this.proposals = new MemoryProposals(project.base(), context.events());
        history.restoreSeen(work.changes().seen());
    }

    /** Lets this agent give tasks to others. An ordinary conversation has no team. */
    public void lead(TeamSetup setup) {
        if (context.budget() != null || !work.allows(Effect.DELEGATE)) return;
        Team made = new Team(context, setup, work, history.permissions(), proposals, null);
        if (!project.talk() && !made.empty()) team = made;
    }

    List<ToolBatch.Receipt> receipts() {
        return calls.receipts();
    }

    /** What the tools have done during this answer. */
    public ToolContext work() {
        return work;
    }

    /** The MCP servers this answer works with. */
    public McpOffers servers() {
        return tools.offers();
    }

    Permissions permissions() {
        return history.permissions();
    }

    boolean remembers() {
        return !history.messages.isEmpty();
    }

    Endpoint endpoint() {
        return context.endpoint();
    }

    int window() {
        return context.config().contextTokens();
    }

    // ----------------------------------------------------------- a question --

    /** Answers one message and returns the last words. */
    String answer(String prompt) throws LlmException, IOException {
        run(prompt, null);
        return history.lastAnswer();
    }

    /**
     * Answers one message.
     *
     * @param skill name of the skill or the built-in command the user chose with "/name", or null
     */
    public void run(String prompt, String skill) throws LlmException, IOException {
        if (!work.current()) {
            progress.notice(McpOffers.changed());
            return;
        }
        if (work.policy().mode() == CapabilityPolicy.Mode.ANALYSIS) {
            conversation.analyze(prompt);
            return;
        }
        if (!work.allows(Effect.READ_PROJECT)) {
            progress.notice(McpOffers.changed());
            return;
        }
        answered = false;
        Runnable forget = history.bookmark();
        history.dropImages();
        history.handover(context.endpoint().model());
        Skill chosen = skill == null || skill.isEmpty() ? null : tools.skill(skill);
        Commands.Command command = chosen == null ? Commands.find(skill) : null;
        if (command != null && command.name().equals(Commands.COMPACT)) {
            conversation.compact();
            save();
            return;
        }
        boolean aboutServers = command != null && command.name().equals(Commands.MCP);
        connectServers(!aboutServers);
        if (aboutServers) {
            progress.text(
                    work.manualServers() ? ServerList.of(tools.offers()) : work.policy().reason());
            return;
        }
        String text = message(prompt, chosen, command);
        if (text == null) return;
        history.user(text);
        try {
            work(prompt);
        } catch (LlmException | IOException | RuntimeException e) {
            // a question that never got an answer is forgotten, so that sending it again does not
            // double it
            if (!answered && !conversation.compacted() && !(e instanceof Cancel.Cancelled))
                forget.run();
            throw e;
        } finally {
            history.closeCalls();
            if (context.cancel().isCancelled()) history.stopped();
            save();
        }
    }

    private void connectServers(boolean tellProblems) {
        if (context.budget() != null
                || context.grants() == null
                || !context.grants().current()
                || !work.manualServers()) return;
        tools.connect(
                context.servers()
                        .open(
                                project,
                                context.config().access() == Access.READ,
                                context.cancel(),
                                progress::status));
        if (tellProblems) tools.offers().notices().forEach(progress::notice);
    }

    /**
     * What the model gets for the words of the user; null when there is nothing to ask it about.
     */
    private String message(String prompt, Skill chosen, Commands.Command command)
            throws IOException {
        String undone = role == null ? FileJournal.takeNotes(context.chatDir()) : "";
        String text =
                undone.isEmpty()
                        ? prompt
                        : "(The user has taken back your changes in: "
                                + undone
                                + ". Read these files again before you change them.)\n\n"
                                + prompt;
        RequestText request = new RequestText(context, progress);
        if (chosen != null) {
            openedSkills.opened(chosen);
            text = request.ofSkill(chosen, text);
        }
        if (command != null) text = request.ofCommand(command, prompt, text);
        return text == null ? null : openedSkills.forRequest(prompt) + text;
    }

    private void save() throws IOException {
        history.save(work.changes().seen());
    }

    // ------------------------------------------------------------- the loop --

    private void work(String prompt) throws LlmException, IOException {
        work.documents(
                project.talk()
                        || Documents.areMentioned(prompt)
                        || history.messages.stream()
                                .anyMatch(m -> Documents.areMentioned(Json.text(m, "content"))));
        McpOffers shown = null;
        JsonArray definitions = null;
        String system = null;
        Usage usage = new Usage(window());
        int empty = 0;
        for (int step = 0; step < context.config().maxSteps(); step++) {
            if (step > 0) takeGuidance(List.of(), 0);
            if (context.budget() != null
                    || tools.revoked()
                    || shown != tools.offers()
                    || !work.current()) {
                boolean active =
                        work.current()
                                && !conversation.withoutTools()
                                && (context.budget() == null
                                        || (step + 1 < context.config().maxSteps()
                                                && context.budget().canOfferTools()));
                definitions = active ? definitions() : new JsonArray();
                system = active ? systemPrompt() : Conversation.TEXT_ONLY;
                shown = tools.offers();
            }
            progress.status(Lang.t("Thinking…", "Думает…"));
            ModelReply r =
                    conversation.ask(
                            system,
                            definitions,
                            project.talk(),
                            new AnswerProgress(progress, this::preparing));
            usage.add(r).show(progress, team == null ? 0 : team.tokens());
            if (r.calls.isEmpty() && r.text.isBlank()) {
                if (r.cutOff() || ++empty > MAX_EMPTY_ANSWERS) throw Conversation.noAnswer(r);
                continue;
            }
            empty = 0;
            answered = true;
            List<JsonObject> arguments = history.answer(r, context.endpoint());
            boolean canContinue = step + 1 < context.config().maxSteps();
            if (r.calls.isEmpty()) {
                if (canContinue && takeGuidance(r.calls, 0)) continue;
                explainEnd(r);
                return;
            }
            if (!calls.accepted(definitions, r, arguments, history)) {
                if (context.budget() != null) return;
                continue;
            }
            carryOut(r, arguments, canContinue);
            save();
        }
        progress.notice(
                Lang.t("The agent has made ", "Агент сделал ")
                        + context.config().maxSteps()
                        + Lang.t(
                                " steps and stopped: this is the limit in the settings. Write"
                                        + " “continue” to let it go on.",
                                " шагов и остановился: это лимит из настроек. Напишите «продолжай»,"
                                        + " чтобы он работал дальше."));
    }

    private JsonArray definitions() {
        JsonArray all = tools.definitions();
        if (context.budget() != null) return all;
        if (context.host().supportsUserQuestions()) all.add(UserQuestion.definition());
        if (canPlan()) all.add(TodoList.definition());
        if (team != null) all.add(team.definition());
        if (keepsMemory()) all.add(MemoryProposals.definition());
        return all;
    }

    private List<String> names() {
        List<String> all = new ArrayList<>(tools.names());
        if (context.host().supportsUserQuestions()) all.add(UserQuestion.TOOL);
        if (canPlan()) all.add(TodoList.TOOL);
        if (team != null) all.add(Team.TOOL);
        if (keepsMemory()) all.add(Memory.TOOL);
        return all;
    }

    private String systemPrompt() {
        SystemPrompt prompt = new SystemPrompt(context, tools, skills);
        return project.talk()
                ? prompt.forTalk()
                : prompt.forProject(role, team == null ? "" : team.rules(), keepsMemory());
    }

    /** A member only writes a line into its report; the agent of the chat has a tool. */
    private boolean canPlan() {
        return role == null && !project.talk() && work.allows(Effect.PROPOSE);
    }

    private boolean keepsMemory() {
        return canPlan() && work.canEdit() && context.host().remembers();
    }

    private String preparing(String toolName) {
        if (ToolCalls.plainName(toolName).equalsIgnoreCase(TodoList.TOOL))
            return Lang.t("Making a plan…", "Составляет план…");
        Tool t = calls.find(toolName);
        return t == null ? Lang.t("Working…", "Работает…") : t.preparing();
    }

    private void explainEnd(ModelReply r) {
        if (r.cutOff()) {
            progress.notice(
                    Lang.t(
                            "The answer was cut: it reached the token limit. Write “continue” or"
                                    + " raise the limit in the settings.",
                            "Ответ обрезан: он достиг лимита токенов. Напишите «продолжай» или"
                                    + " увеличьте лимит в настройках."));
        } else if (r.finish.equals("content_filter")) {
            progress.notice(
                    Lang.t(
                            "The provider stopped the answer with its content filter.",
                            "Провайдер остановил ответ своим фильтром содержимого."));
        }
    }

    // ------------------------------------------------------------ the calls --

    /** A provider needs a result for every proposed call before the next user message. */
    private boolean takeGuidance(List<ToolCall> pending, int from) {
        context.cancel().check();
        String text = guidance.get();
        if (text == null) return false;
        for (int i = from; i < pending.size(); i++) {
            history.toolResult(
                    pending.get(i).id(), "Skipped because the user redirected the task.");
        }
        history.user(text);
        return true;
    }

    private void carryOut(ModelReply r, List<JsonObject> arguments, boolean canContinue)
            throws IOException {
        List<Path> images = new ArrayList<>();
        for (int i = 0; i < r.calls.size(); i++) {
            ToolCall call = r.calls.get(i);
            JsonObject json = arguments.get(i);
            context.host().beforeStep(context.cancel());
            if (canContinue && takeGuidance(r.calls, i)) break;
            if (context.budget() != null && !context.budget().canContinue()) return;
            ToolResult result = carryOut(call.name(), new ToolArguments(json));
            calls.completed(call.id(), result);
            String skill = skillFor(call.name(), new ToolArguments(json), result);
            history.toolResult(
                    call.id(),
                    Secrecy.mask(
                            (result.content().isEmpty() ? "(no output)" : result.content()) + skill,
                            context.endpoint().key()));
            if (result.image() != null) images.add(result.image());
        }
        if (!images.isEmpty()) history.showImages(images, work);
    }

    private ToolResult carryOut(String name, ToolArguments a) {
        String plain = ToolCalls.plainName(name);
        if (conversation.withoutTools() || !work.current())
            return ToolResult.fail(McpOffers.changed());
        if (canPlan() && plain.equalsIgnoreCase(TodoList.TOOL)) return TodoList.show(a, progress);
        if (plain.equalsIgnoreCase(Memory.TOOL) && keepsMemory()) return proposals.run(a);
        String step = calls.nextStep();
        if (plain.equalsIgnoreCase(UserQuestion.TOOL) && context.host().supportsUserQuestions())
            return UserQuestion.ask(step, a, context, progress, calls);
        if (plain.equalsIgnoreCase(Team.TOOL) && team != null && work.allows(Effect.DELEGATE)) {
            ToolResult refused = calls.refuseRepeated(step, Team.TOOL, team.view(a), a);
            return refused != null ? refused : team.delegate(step, a);
        }
        Tool tool = calls.find(name);
        return tool == null
                ? calls.refuseUnknown(step, plain, a, names())
                : calls.run(step, tool, a);
    }

    /**
     * When the agent touches a file that has its own skill, the instructions come with the result.
     */
    private String skillFor(String name, ToolArguments a, ToolResult result) throws IOException {
        Tool tool = calls.find(name);
        if (tool == null || result.error()) return "";
        switch (tool.name()) {
            case "Skill" -> {
                Skill s = tools.skill(String.valueOf(a.text("name", "skill")));
                if (s != null) openedSkills.opened(s);
                return "";
            }
            case "Read", "Edit", "Write" -> {
                return openedSkills.forFile(String.valueOf(a.text("file_path", "path")));
            }
            default -> {
                return "";
            }
        }
    }
}
