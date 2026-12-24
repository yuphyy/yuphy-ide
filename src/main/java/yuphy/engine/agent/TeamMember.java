// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import com.google.gson.JsonObject;

import yuphy.engine.api.AgentEvents;
import yuphy.engine.api.Role;
import yuphy.engine.change.FileJournal;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Json;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.common.Texts;
import yuphy.engine.llm.LlmException;
import yuphy.engine.tool.CallView;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * One agent on one task; in the next rounds it goes on with what it remembers. The chat shows its
 * steps inside the step of its work.
 */
final class TeamMember implements AgentEvents {
    private static final int MAX_DETAIL = 12_000;
    private static final int MAX_COMMAND = 200;

    private final Role role;
    private final Team team;
    private final Progress progress;
    private final Worker worker;
    private final List<String> commands = new ArrayList<>();

    /** The step of the chat that shows this piece of work: "t3". */
    private String run = "";

    private String taskId = "";
    private int round;

    private int tokens;
    private Boolean tokensPartial;

    /**
     * @param memory where the agent keeps its conversation; null when it is asked only once
     */
    TeamMember(Role role, Team team, Progress progress, String title, Path memory)
            throws LlmException {
        this.role = role;
        this.team = team;
        this.progress = progress;
        this.worker = team.worker(role, title, memory, this);
    }

    Role role() {
        return role;
    }

    /** "Reviewer (glm-5.4)" */
    String title() {
        return role.name() + " (" + worker.label() + ")";
    }

    boolean remembers() {
        return worker.remembers();
    }

    int window() {
        return worker.window();
    }

    /** Commands it has run in this round, with their outcome. */
    List<String> commands() {
        return commands;
    }

    void beginRound(FileJournal journal, String taskId, int round) {
        if (journal != null) worker.journal(journal);
        this.taskId = taskId;
        this.round = round;
        commands.clear();
    }

    /**
     * Does a piece of work, shows it as a step and returns the last words.
     *
     * @param about a few words about this round, may be empty
     * @param verdict finds in the last words what the step should say about the outcome
     */
    String work(String prompt, String about, Function<String, WorkReview.Verdict> verdict)
            throws LlmException, IOException {
        run = team.nextRun();
        tokens = 0;
        tokensPartial = null;
        long started = System.currentTimeMillis();
        CallView view =
                new CallView(
                        role.name(),
                        worker.label() + (about.isEmpty() ? "" : ", " + about),
                        "Agent");
        progress.send(described(Progress.step(run, view, "run")));
        String state = "err", said = "", note = "";
        WorkReview.Verdict outcome = null;
        try {
            said = Secrecy.mask(worker.work(Secrecy.mask(prompt)));
            state = "ok";
            outcome = verdict.apply(said);
            note = outcome == null ? "" : outcome.label();
            return said;
        } catch (LlmException e) {
            said = Secrecy.mask(e.getMessage());
            throw e;
        } catch (Cancel.Cancelled e) {
            state = "denied";
            note = Lang.t("stopped", "остановлен");
            throw e;
        } finally {
            team.spend(tokens);
            JsonObject o = described(Progress.step(run, view, state));
            if (tokensPartial != null) {
                o.addProperty("tokens", tokens);
                o.addProperty("tokensPartial", tokensPartial);
            }
            if (outcome != null && outcome.id() != null) o.addProperty("outcome", outcome.id());
            o.addProperty("note", note(note, System.currentTimeMillis() - started));
            if (!said.isBlank()) o.addProperty("detail", Texts.cutMiddle(said, MAX_DETAIL));
            progress.send(o);
        }
    }

    private String note(String outcome, long millis) {
        return Stream.of(
                        outcome,
                        Texts.duration(millis),
                        tokens == 0
                                ? ""
                                : (tokens + 500) / 1000 + Lang.t("k tokens", " тыс. токенов"))
                .filter(s -> !s.isEmpty())
                .collect(Collectors.joining(" · "));
    }

    /** What the picture of the team needs to know. */
    private JsonObject described(JsonObject step) {
        step.addProperty("role", role.kind());
        step.addProperty("model", worker.label());
        step.addProperty("outside", worker instanceof OutsideWorker);
        if (!taskId.isEmpty()) {
            step.addProperty("taskId", taskId);
            step.addProperty("round", round);
        }
        if (!worker.page().isEmpty()) step.addProperty("page", worker.page());
        return step;
    }

    // ----------------------------------------------- the events of its work --

    /** The words of a member go into its report, not into the answer to the user. */
    @Override
    public void send(JsonObject e) {
        switch (e.get("type").getAsString()) {
            case "step" -> {
                rememberCommand(e);
                progress.send(inside(e));
            }
            case "status", "notice" -> {
                JsonObject o = e.deepCopy();
                o.addProperty("text", role.name() + ": " + Json.text(e, "text"));
                progress.send(o);
            }
            case "usage" -> {
                // Each event replaces the running total for this run.
                tokens =
                        e.has("reported")
                                ? e.get("reported").getAsInt()
                                : Json.number(e, "input") + Json.number(e, "output");
                tokensPartial = e.has("partial") && e.get("partial").getAsBoolean();
            }
            default -> {}
        }
    }

    @Override
    public String ask(String id, JsonObject e) {
        return progress.ask(run + "." + id, inside(e));
    }

    /**
     * The same step as a part of this piece of work. One who works outside may have helpers of its
     * own.
     */
    private JsonObject inside(JsonObject step) {
        JsonObject o = step.deepCopy();
        String parent = Texts.orEmpty(Json.text(step, "parent"));
        o.addProperty("id", run + "." + Json.text(step, "id"));
        o.addProperty("parent", parent.isEmpty() ? run : run + "." + parent);
        if (parent.isEmpty()) o.addProperty("by", role.name());
        return o;
    }

    private void rememberCommand(JsonObject step) {
        String state = Json.text(step, "state");
        if (!List.of("Bash", "PowerShell").contains(Json.text(step, "tool"))
                || !state.equals("ok") && !state.equals("err")) return;
        String
                command =
                        Texts.cutEnd(
                                Secrecy.mask(Json.text(step, "target"))
                                        .strip()
                                        .replaceAll("\\s*\\R\\s*", " ⏎ "),
                                MAX_COMMAND),
                note = Texts.orEmpty(Json.text(step, "note"));
        String outcome =
                state.equals("ok")
                        ? Lang.t("done", "выполнена")
                        : Lang.t("failed", "ошибка") + (note.isEmpty() ? "" : ", " + note);
        commands.add("`" + command.replace('`', '\'') + "` – " + outcome);
    }
}
