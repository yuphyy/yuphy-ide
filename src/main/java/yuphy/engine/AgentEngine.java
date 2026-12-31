// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine;

import com.google.gson.JsonObject;

import yuphy.engine.agent.Agent;
import yuphy.engine.agent.AnswerContext;
import yuphy.engine.agent.Commands;
import yuphy.engine.agent.History;
import yuphy.engine.agent.MemoryProposals;
import yuphy.engine.agent.Team;
import yuphy.engine.api.Access;
import yuphy.engine.api.AgentConfig;
import yuphy.engine.api.AgentEvents;
import yuphy.engine.api.CapabilityPolicy;
import yuphy.engine.api.Host;
import yuphy.engine.api.ModelConnection;
import yuphy.engine.api.ProjectInfo;
import yuphy.engine.api.Role;
import yuphy.engine.api.TeamSetup;
import yuphy.engine.change.FileJournal;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Texts;
import yuphy.engine.file.Folders;
import yuphy.engine.llm.Endpoint;
import yuphy.engine.llm.EndpointFactory;
import yuphy.engine.llm.LlmException;
import yuphy.engine.llm.Models;
import yuphy.engine.material.MaterialWork;
import yuphy.engine.material.SourceRef;
import yuphy.engine.mcp.McpServers;
import yuphy.engine.tool.ToolArguments;
import yuphy.engine.tool.ToolContext;
import yuphy.engine.tool.ToolResult;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/**
 * The engine for a program with a window: answers questions of the user, one at a time in every
 * chat.
 */
public final class AgentEngine implements AutoCloseable {
    private static final Pattern CHAT_ID = Pattern.compile("[A-Za-z0-9_-]{6,64}");

    /** The user has probably looked away from an answer that takes longer. */
    private static final long LONG_ANSWER_MILLIS = 20_000;

    private final Host host;
    private final McpServers servers;
    private final Map<String, AnswerRun> running = new ConcurrentHashMap<>();

    public AgentEngine(Host host) {
        this.host = host;
        this.servers = new McpServers(host);
    }

    /** Where files of a chat are: the attached ones and the ones that were made for the user. */
    public static Path chatDir(Host host, String project, String chat) {
        if (!CHAT_ID.matcher(chat).matches())
            throw new IllegalArgumentException("bad chat id " + chat);
        return host.dataDir().resolve(project).resolve("chats").resolve(chat);
    }

    private Path chatDir(ProjectInfo p, String chat) {
        return chatDir(host, p.key(), chat);
    }

    private static String key(ProjectInfo p, String chat) {
        return p.key() + "/" + chat;
    }

    // -------------------------------------------------------------- answers --

    /**
     * Answers a question and returns when the answer has ended. Everything that happens goes to
     * {@code events}, mistakes too.
     */
    public void ask(ProjectInfo p, String chat, Question q, Consumer<JsonObject> events)
            throws IOException {
        ask(p, chat, q, () -> null, events);
    }

    /**
     * Only the lead agent reads follow-ups. They belong to this run, even if the chat is reused.
     */
    public void ask(
            ProjectInfo p,
            String chat,
            Question q,
            Supplier<String> guidance,
            Consumer<JsonObject> events)
            throws IOException {
        ask(p, chat, q, q.team() ? host.team() : TeamSetup.NONE, guidance, events);
    }

    /** The roster belongs to this request. A settings edit must not redirect work in progress. */
    public void ask(
            ProjectInfo p,
            String chat,
            Question q,
            TeamSetup roster,
            Supplier<String> guidance,
            Consumer<JsonObject> events)
            throws IOException {
        ask(p, chat, q, roster, guidance, events, host);
    }

    public void ask(
            ProjectInfo p,
            String chat,
            Question q,
            TeamSetup roster,
            Supplier<String> guidance,
            Consumer<JsonObject> events,
            Host host)
            throws IOException {
        if (q.prompt().isBlank()) throw new EngineException("empty prompt");
        ModelConnection connection = host.connection(q.connection());
        AgentConfig settings = connection.config();
        String model = Models.valid(q.model()) ? q.model() : Texts.orEmpty(settings.model()).trim();
        long started = System.currentTimeMillis();
        AnswerRun run = new AnswerRun(events);
        carryOut(
                p,
                chat,
                run,
                dir -> {
                    run.send(event("start", "model", Models.label(model)));
                    Endpoint endpoint =
                            EndpointFactory.create(
                                    settings,
                                    connection.key().get(),
                                    model,
                                    EndpointFactory.reasoning(
                                            settings, model, q.effort(), settings.effort()));
                    Agent agent =
                            new Agent(
                                    new AnswerContext(
                                            host,
                                            p,
                                            settings.allowing(access(p, q)),
                                            dir,
                                            endpoint,
                                            host.taskWorkspace(p) ? null : servers,
                                            run,
                                            run.cancel()));
                    agent.work().attachments(q.attachments(), q.connection());
                    if (q.team()) agent.lead(roster);
                    agent.steerFrom(guidance);
                    run.watch(agent.work(), new FolderState(dir));
                    agent.run(q.prompt(), q.skill());
                });
        if (!run.cancel().isCancelled()
                && System.currentTimeMillis() - started > LONG_ANSWER_MILLIS) {
            host.attention(
                    p,
                    Lang.t("The agent has finished", "Агент закончил")
                            + (q.title().isBlank() ? "." : ": " + q.title()));
        }
    }

    /**
     * An ordinary conversation never runs commands, and a command like /review never changes files.
     */
    private Access access(ProjectInfo p, Question q) {
        Access wanted = q.access();
        if (p.talk() && wanted != Access.READ) wanted = Access.EDIT;
        Commands.Command command = Commands.find(q.skill());
        if (command == null || !command.readOnly()) return wanted;
        Access allowed =
                wanted != null ? wanted : host.connection(q.connection()).config().access();
        // some of them need git, with the user's permission
        return command.needsGit() && allowed.mayRun() ? allowed : Access.READ;
    }

    /**
     * Gives a task to the team for an agent of another program that leads it. The events end with
     * "result" and "spent".
     */
    public void delegate(ProjectInfo p, String chat, TeamOrder order, Consumer<JsonObject> events)
            throws IOException {
        delegate(p, chat, order, host.team(), events);
    }

    public void delegate(
            ProjectInfo p,
            String chat,
            TeamOrder order,
            TeamSetup roster,
            Consumer<JsonObject> events)
            throws IOException {
        AgentConfig config = host.connection(order.connection()).config().allowing(order.access());
        AnswerRun run = new AnswerRun(events);
        carryOut(
                p,
                chat,
                run,
                dir -> {
                    ToolContext work = new ToolContext(host, p, config, dir, false, run.cancel());
                    run.watch(work, null);
                    Role lead =
                            new Role(
                                    "",
                                    "",
                                    "",
                                    "",
                                    "",
                                    order.connection(),
                                    order.model(),
                                    order.effort());
                    Team team =
                            new Team(
                                    new AnswerContext(
                                            host, p, config, dir, null, servers, run, run.cancel()),
                                    roster,
                                    work,
                                    History.load(dir).permissions(),
                                    new MemoryProposals(p.base(), run),
                                    lead);
                    ToolResult r =
                            !work.allows(yuphy.engine.api.CapabilityPolicy.Effect.DELEGATE)
                                            || team.empty()
                                    ? ToolResult.fail(
                                            "There is no team here: do the task yourself.")
                                    : team.delegate(
                                            order.step(), new ToolArguments(order.arguments()));
                    JsonObject result = event("result", "text", r.content());
                    result.addProperty("error", r.error());
                    run.send(result);
                    JsonObject spent = event("spent");
                    spent.addProperty("tokens", team.tokens());
                    run.send(spent);
                });
    }

    private interface Job {
        void run(Path chatDir) throws LlmException, IOException;
    }

    /** An earlier answer in the same chat is stopped first. */
    private void carryOut(ProjectInfo p, String chat, AnswerRun run, Job job) throws IOException {
        Path dir = Files.createDirectories(chatDir(p, chat));
        AnswerRun earlier = running.put(key(p, chat), run);
        if (earlier != null) earlier.stop();
        try {
            job.run(dir);
        } catch (Cancel.Cancelled e) {
            run.send(event("stopped"));
        } catch (LlmException e) {
            JsonObject o = event("error", "message", e.getMessage());
            o.addProperty("settings", e.settingsMayHelp());
            run.send(o);
        } catch (IOException | RuntimeException e) {
            host.log("The agent failed", e);
            run.send(
                    event(
                            "error",
                            "message",
                            Lang.t("Internal error: ", "Внутренняя ошибка: ") + e));
        } finally {
            finish(p, chat, dir, run);
        }
    }

    private void finish(ProjectInfo p, String chat, Path dir, AnswerRun run) {
        try {
            run.refuseQuestions();
            run.showFiles(dir, p.base());
            if (run.touchedProject()) host.projectChanged(p);
            run.send(event("done"));
        } catch (IOException | RuntimeException e) {
            host.log("Finishing the answer failed", e);
        } finally {
            running.remove(key(p, chat), run);
            run.end();
        }
    }

    private static JsonObject event(String type) {
        JsonObject o = new JsonObject();
        o.addProperty("type", type);
        return o;
    }

    private static JsonObject event(String type, String key, String value) {
        JsonObject o = event(type);
        o.addProperty(key, value);
        return o;
    }

    /** Asks the answer of this chat to stop; it ends a little later. */
    public void stop(ProjectInfo p, String chat) {
        AnswerRun run = running.get(key(p, chat));
        if (run != null) run.cancel().cancel();
    }

    /**
     * What the user has answered to a question of the agent.
     *
     * @param answer see {@link AgentEvents#ask}
     */
    public void answer(ProjectInfo p, String chat, String question, String answer)
            throws EngineException {
        AnswerRun run = running.get(key(p, chat));
        if (run == null || !run.answer(question, answer))
            throw new EngineException(
                    Lang.t(
                            "The agent is no longer waiting for this answer.",
                            "Агент уже не ждёт ответа на этот вопрос."));
    }

    // ---------------------------------------------------------------- files --

    /**
     * @see Attachments#attach
     */
    public Attachments.Attached attach(ProjectInfo p, String chat, Path file) throws IOException {
        return attach(
                p,
                chat,
                file,
                SourceRef.Stamp.of(file),
                0,
                0,
                "",
                new MaterialWork(),
                new Cancel());
    }

    public Attachments.Attached attach(
            ProjectInfo p,
            String chat,
            Path file,
            SourceRef.Stamp stamp,
            int from,
            int to,
            String recipient,
            MaterialWork work,
            Cancel cancel)
            throws IOException {
        cancel.check();
        var policy = CapabilityPolicy.current(host, p);
        try {
            if (policy.decide(Access.READ, CapabilityPolicy.Effect.READ_SELECTED)
                    != CapabilityPolicy.Decision.ALLOW) throw SourceRef.denied();
            Path dir = chatDir(p, chat);
            if (!dir.normalize().equals(dir) || !dir.startsWith(host.dataDir()))
                throw SourceRef.denied();
            Path root = Files.createDirectories(host.dataDir()).toRealPath();
            dir = root.resolve(host.dataDir().relativize(dir));
            for (Path next = dir; !next.equals(root); next = next.getParent()) {
                if (Files.exists(next, java.nio.file.LinkOption.NOFOLLOW_LINKS)
                        && !next.equals(next.toRealPath())) throw SourceRef.denied();
            }
            return Attachments.attach(
                    p,
                    Files.createDirectories(dir),
                    file,
                    stamp,
                    from,
                    to,
                    recipient,
                    work,
                    cancel,
                    () -> policy.equals(CapabilityPolicy.current(host, p)));
        } catch (EngineException e) {
            throw e;
        } catch (IOException e) {
            cancel.check();
            throw new EngineException(
                    Lang.t(
                            "Cannot attach this file. Check access and select it again.",
                            "Не удалось прикрепить файл. Проверьте доступ и выберите его заново."));
        }
    }

    /** Puts back the content a file had before an answer. */
    public void takeBack(ProjectInfo p, String chat, String run, int number) throws IOException {
        Path dir = chatDir(p, chat);
        FileJournal.SavedChange c = FileJournal.find(dir, run, number);
        if (c == null)
            throw new EngineException(
                    Lang.t(
                            "The previous content of this file is no longer kept.",
                            "Прежнее содержимое этого файла уже не хранится."));
        if (running.containsKey(key(p, chat)))
            throw new EngineException(
                    Lang.t(
                            "The agent is still working. Stop it and try again.",
                            "Агент ещё работает. Остановите его и повторите."));
        if (host.taskWorkspace(p)) yuphy.engine.file.TaskFiles.check(p.base(), c.file());
        String problem = FileJournal.restore(dir, c);
        if (problem != null) throw new EngineException(problem);
        host.projectChanged(p);
    }

    public void revokeMcp(ProjectInfo p, String chat) {
        servers.revoke(p.key(), chatDir(p, chat));
    }

    public void revokeMcp() {
        servers.revoke(null, null);
    }

    public void deleteChat(ProjectInfo p, String chat) throws IOException {
        revokeMcp(p, chat);
        AnswerRun run = running.get(key(p, chat));
        if (run != null) run.stop();
        Folders.delete(chatDir(p, chat));
    }

    // ------------------------------------------------------------------ end --

    /** The project is closed: its answers are stopped and its MCP servers are not needed. */
    public void closeProject(ProjectInfo p) {
        running.forEach((key, run) -> {
            if (key.startsWith(key(p, ""))) run.cancel().cancel();
        });
        servers.close(p.key());
    }

    @Override
    public void close() {
        running.values().forEach(r -> r.cancel().cancel());
        servers.close();
    }
}
