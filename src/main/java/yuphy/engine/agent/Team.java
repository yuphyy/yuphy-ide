// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import com.google.gson.JsonObject;

import yuphy.engine.api.Access;
import yuphy.engine.api.AgentConfig;
import yuphy.engine.api.AgentEvents;
import yuphy.engine.api.ModelConnection;
import yuphy.engine.api.OutsideAgent;
import yuphy.engine.api.Role;
import yuphy.engine.api.TeamSetup;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Texts;
import yuphy.engine.llm.Efforts;
import yuphy.engine.llm.Endpoint;
import yuphy.engine.llm.EndpointFactory;
import yuphy.engine.llm.LlmException;
import yuphy.engine.llm.Models;
import yuphy.engine.tool.CallView;
import yuphy.engine.tool.ToolArguments;
import yuphy.engine.tool.ToolContext;
import yuphy.engine.tool.ToolResult;
import yuphy.engine.tool.ToolSchema;

import java.io.IOException;
import java.nio.file.Path;
import java.util.List;

/**
 * Agents that work for the agent of a chat. It gives them tasks with one tool; the program itself
 * carries the work from the one who does it to the ones who check it and back, so nothing depends
 * on whether a model remembers to do that.
 */
public final class Team {
    static final String TOOL = "Delegate";
    private static final int MAX_ANSWER = 12_000;
    private static final int MAX_DETAIL = 20_000;

    private final AnswerContext context;
    private final TeamSetup setup;
    private final ToolContext lead;
    private final Permissions permissions;
    private final MemoryProposals proposals;

    /**
     * Works for the agents "with the model of the chat" when the chat is led by somebody outside;
     * null otherwise.
     */
    private final Role substitute;

    private final Progress progress;
    private int tokens;
    private int runs;

    /**
     * @param lead what the one who leads may do; the changes of the team are added to its own
     * @param permissions what the user has allowed in this chat
     * @param substitute connection, model and effort for the agents that have none of their own, or
     *     null
     */
    public Team(
            AnswerContext context,
            TeamSetup setup,
            ToolContext lead,
            Permissions permissions,
            MemoryProposals proposals,
            Role substitute) {
        this.context = context;
        this.setup = setup;
        this.lead = lead;
        this.permissions = permissions;
        this.proposals = proposals;
        this.substitute = substitute;
        this.progress = new Progress(context.events());
    }

    /** Nobody can be given a task. */
    public boolean empty() {
        return callable().isEmpty();
    }

    private List<Role> callable() {
        return setup.callable(lead.canEdit());
    }

    TeamSetup setup() {
        return setup;
    }

    ToolContext lead() {
        return lead;
    }

    /** Tokens all the agents of the team have taken in this answer. */
    public int tokens() {
        return tokens;
    }

    void spend(int more) {
        tokens += more;
    }

    String nextRun() {
        return "t" + ++runs;
    }

    /** A path as the user knows it. */
    String shown(Path f) {
        Path base = context.project().base();
        return f.startsWith(base) ? Texts.slashes(base.relativize(f)) : f.toString();
    }

    /** False when the user does not want proposals. */
    boolean propose(List<String> notes) {
        if (!context.host().remembers()) return false;
        proposals.propose(notes, List.of());
        return true;
    }

    // ------------------------------------------------------ what models see --

    JsonObject definition() {
        return ToolSchema.function(
                TOOL,
                "Gives a task to an agent of your team and waits for the result. The agent does not"
                        + " see this conversation: it knows only what you write here.",
                ToolSchema.properties(
                        "agent",
                                ToolSchema.choice(
                                        "Who does it",
                                        callable().stream().map(Role::name).toList()),
                        "title", ToolSchema.property("string", "The task in a few words"),
                        "task",
                                ToolSchema.property(
                                        "string",
                                        "What must be the result and why. Not the steps, unless"
                                                + " they matter"),
                        "accept",
                                ToolSchema.list(
                                        "Conditions of acceptance that can be checked, one in each"
                                            + " item: what must work, which tests must pass, what"
                                            + " must stay as it was",
                                        ToolSchema.property("string", "A condition")),
                        "context",
                                ToolSchema.property(
                                        "string",
                                        "What you already know and the agent does not: paths with"
                                                + " line numbers, decisions made with the user,"
                                                + " restrictions. Do not copy code from files"),
                        "continue",
                                ToolSchema.property(
                                        "string",
                                        "Id of an earlier task to go on with; then task says what"
                                                + " is to be done now")),
                "agent",
                "title",
                "task");
    }

    String rules() {
        return TeamRules.forLead(setup, lead.canEdit(), context.project().base());
    }

    CallView view(ToolArguments a) {
        String who = a.text("agent"), title = a.text("title", "task");
        return new CallView(
                Lang.t("Task", "Поручение"),
                (who == null ? "" : who + ": ") + (title == null ? "" : firstLine(title)),
                TOOL);
    }

    private static String firstLine(String s) {
        return s.strip().lines().findFirst().orElse("");
    }

    // ----------------------------------------------------------- delegation --

    /** The arguments make no sense; the lead reads the message and tries again. */
    private static final class Refused extends Exception {
        Refused(String message) {
            super(message);
        }
    }

    /** What the lead gets and the file of the task; the file is null for a question. */
    private record Done(ToolResult result, String file) {}

    /** Gives a task and shows it as a step of the chat. */
    public ToolResult delegate(String step, ToolArguments a) {
        CallView view = view(a);
        progress.send(Progress.step(step, view, "run"));
        Done done;
        try {
            done = carryOut(a);
        } catch (Refused e) {
            done = new Done(ToolResult.fail(e.getMessage()), null);
        } catch (IOException e) {
            done =
                    new Done(
                            ToolResult.fail(
                                    "The file "
                                            + Handover.FILE
                                            + " could not be written: "
                                            + e.getMessage()),
                            null);
        } catch (Cancel.Cancelled e) {
            progress.send(Progress.step(step, view, "denied"));
            throw e;
        }
        ToolResult r = done.result;
        JsonObject o = Progress.step(step, view, r.error() ? "err" : "ok");
        if (!r.note().isEmpty()) o.addProperty("note", r.note());
        o.addProperty(
                "detail",
                Texts.cutMiddle(r.detail().isEmpty() ? r.content() : r.detail(), MAX_DETAIL));
        if (done.file != null) o.addProperty("file", done.file);
        progress.send(o);
        return r;
    }

    private Done carryOut(ToolArguments a) throws IOException, Refused {
        String task = a.text("task"),
                title = a.text("title"),
                known = Texts.orEmpty(a.text("context"));
        if (task == null || task.isBlank()) throw new Refused("Argument task is required.");
        if (title == null || title.isBlank()) title = firstLine(task);
        Role role = find(a.text("agent"));
        return role.helps()
                ? new Done(ask(role, title, task, known), null)
                : work(role, title, task, a.strings("accept"), known, a.text("continue"));
    }

    private Role find(String name) throws Refused {
        List<Role> all = callable();
        String n = name == null ? "" : name.strip();
        for (Role r : all) if (r.name().equalsIgnoreCase(n)) return r;
        if (all.size() == 1 && n.isEmpty()) return all.get(0);
        throw new Refused(
                "There is no agent \""
                        + n
                        + "\". The agents are: "
                        + String.join(", ", all.stream().map(Role::name).toList())
                        + ".");
    }

    /** A question to an agent that only looks: nothing is handed over, so there is no file. */
    private ToolResult ask(Role role, String title, String task, String known) throws IOException {
        String prompt =
                "# "
                        + title.strip()
                        + "\n\n"
                        + task.strip()
                        + (known.isBlank()
                                ? ""
                                : "\n\n## What is known already\n\n" + known.strip());
        try {
            String said = member(role, title, null).work(prompt, "", s -> null);
            return said.isBlank()
                    ? ToolResult.fail(role.name() + " gave no answer.")
                    : new ToolResult(Texts.cutMiddle(said, MAX_ANSWER), false, "", said, null);
        } catch (LlmException e) {
            return failed(role, e);
        }
    }

    static ToolResult failed(Role role, LlmException e) {
        return ToolResult.fail(
                role.name()
                        + " could not work, the provider said: "
                        + e.getMessage()
                        + "\n"
                        + "Do the task yourself if it is small, or tell the user what has to be"
                        + " corrected in the settings.");
    }

    private Done work(
            Role role, String title, String task, List<String> accept, String known, String earlier)
            throws IOException, Refused {
        boolean again = earlier != null && !earlier.isBlank();
        Path base = context.project().base();
        Handover file =
                again
                        ? Handover.open(base, earlier)
                        : Handover.create(base, title, task, accept, known);
        if (file == null)
            throw new Refused(
                    "There is no task \""
                            + earlier
                            + "\" in "
                            + Handover.DIR
                            + ". Leave continue empty to begin a new one.");
        TeamMember worker;
        try {
            worker = member(role, title, memory(file, role));
        } catch (LlmException e) {
            return new Done(failed(role, e), null);
        }
        String prompt = again ? continued(file, worker, task, accept, known) : file.task();
        Handover.State state = Handover.State.STOPPED;
        try {
            file.state(Handover.State.WORK);
            TeamTask.Outcome o = new TeamTask(this, file, worker, title).run(prompt);
            state = o.state();
            file.state(state);
            String note =
                    state.text()
                            + (o.rounds() > 1
                                    ? Lang.t(", rounds: ", ", кругов: ") + o.rounds()
                                    : "");
            // the user sees the file itself
            return new Done(
                    new ToolResult(
                            o.text(), state == Handover.State.STOPPED, note, file.text(), null),
                    file.place());
        } finally {
            file.state(state);
        }
    }

    private static String continued(
            Handover file, TeamMember worker, String task, List<String> accept, String known) {
        String now =
                "\n\n## What is to be done now\n\n"
                        + task.strip()
                        + (accept.isEmpty()
                                ? ""
                                : "\n\nConditions of acceptance:\n- " + String.join("\n- ", accept))
                        + (known.isBlank() ? "" : "\n\n" + known.strip());
        return (worker.remembers() ? "The lead agent goes on with the task." : file.everything())
                + now;
    }

    // -------------------------------------------------------------- members --

    /** What the agents remember of a task lies with the chat, not in the project. */
    Path memory(Handover file, Role r) {
        return context.chatDir()
                .resolve(".agent")
                .resolve("team")
                .resolve(file.id)
                .resolve(r.id().replaceAll("[^\\w-]", "_"));
    }

    TeamMember member(Role role, String title, Path memory) throws LlmException {
        return new TeamMember(role, this, progress, title, memory);
    }

    Worker worker(Role role, String title, Path memory, AgentEvents events) throws LlmException {
        OutsideAgent outside = outside(role, title, memory);
        return outside != null
                ? new OutsideWorker(outside, lead, events, context.cancel())
                : new ModelWorker(model(role, memory, events), lead, permissions);
    }

    /** Null when this agent works with a model of a provider. */
    private OutsideAgent outside(Role r, String title, Path memory) {
        Role real = r;
        if (r.connection().isEmpty() && substitute != null) {
            real =
                    new Role(
                            r.id(),
                            r.name(),
                            r.kind(),
                            r.purpose(),
                            r.instructions(),
                            substitute.connection(),
                            substitute.model(),
                            r.effort().isEmpty() ? substitute.effort() : r.effort());
        }
        if (real.connection().isEmpty()) return null;
        Access access = r.helps() ? Access.READ : context.config().access();
        return context.host()
                .outside(
                        context.project(),
                        context.chatDir(),
                        real,
                        access,
                        title,
                        TeamRules.forMember(r, context.host().remembers()),
                        memory);
    }

    /**
     * @param memory where the agent keeps its conversation; null when it is asked only once
     */
    private Agent model(Role r, Path memory, AgentEvents events) throws LlmException {
        AgentConfig config = context.config();
        Endpoint endpoint = context.endpoint();
        if (r.connection().isEmpty()) {
            if (endpoint == null)
                throw new LlmException(
                        LlmException.Kind.CONFIG,
                        Lang.t(
                                "Choose a model for this agent in the settings of the team.",
                                "Выберите этому агенту модель в настройках команды."));
            endpoint =
                    endpoint.withEffort(
                            Efforts.pick(
                                    endpoint.model(),
                                    config.codexModels(),
                                    r.effort(),
                                    endpoint.effort()));
        } else {
            ModelConnection c = context.host().connection(r.connection());
            config = c.config().allowing(config.access());
            String model =
                    Models.valid(r.model()) ? r.model() : Texts.orEmpty(config.model()).trim();
            endpoint =
                    EndpointFactory.create(
                            config,
                            c.key().get(),
                            model,
                            Efforts.pick(model, config.codexModels(), r.effort(), config.effort()));
        }
        if (r.helps()) config = config.allowing(Access.READ);
        History history =
                History.load(
                        memory == null
                                ? context.chatDir()
                                        .resolve(".agent")
                                        .resolve("team")
                                        .resolve("once")
                                : memory);
        if (memory == null) history.clear();
        return new Agent(context.with(config, endpoint, events), r, history);
    }
}
