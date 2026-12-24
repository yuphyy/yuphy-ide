// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonObject;

import yuphy.engine.api.Role;
import yuphy.engine.api.TeamSetup;
import yuphy.engine.testing.Lab;

import java.util.List;

public final class CommandRoundTest {
    private CommandRoundTest() {}

    public static void run() {
        test(
                "team: the command exit survives a success claim, acceptance and a continuation",
                () -> {
                    try (Lab lab = new Lab()) {
                        Role worker = new Role("w", "Worker", Role.WORK, "", "", "", "", "");
                        Role reviewer = new Role("r", "Checker", Role.REVIEW, "", "", "", "", "");
                        lab.host.team = new TeamSetup(List.of(worker, reviewer), 0);
                        lab.access("full");
                        lab.api.then(
                                calls(
                                        "Delegate",
                                        args(
                                                "agent",
                                                "Worker",
                                                "title",
                                                "Build",
                                                "task",
                                                "Check it")),
                                calls("Bash", args("command", "exit 1")),
                                text("Everything passed."),
                                text("VERDICT: ACCEPT"),
                                text("Done."));
                        lab.ask("Check");
                        JsonObject run = lab.step("Worker", "ok");
                        JsonObject review = lab.step("Checker", "ok");
                        JsonObject failed = lab.step("Команда", "err");
                        String id = run.get("taskId").getAsString();
                        same(failed.get("parent"), run.get("id"));
                        same(failed.get("exitCode").getAsInt(), 1);
                        same(run.get("round").getAsInt(), 1);
                        same(review.get("taskId").getAsString(), id);
                        same(review.get("round").getAsInt(), 1);
                        same(review.get("outcome").getAsString(), "accept");
                        lab.api.then(
                                calls(
                                        "Delegate",
                                        args(
                                                "agent",
                                                "Worker",
                                                "title",
                                                "More",
                                                "task",
                                                "Continue",
                                                "continue",
                                                id)),
                                calls("Bash", args("command", "exit 0")),
                                text("Checked."),
                                text("VERDICT: ACCEPT"),
                                text("Done."));
                        lab.ask("Continue");
                        same(lab.step("Worker", "ok").get("round").getAsInt(), 2);
                        same(lab.step("Checker", "ok").get("round").getAsInt(), 2);
                        same(lab.step("Checker", "ok").get("taskId").getAsString(), id);
                        same(lab.step("Команда", "ok").get("exitCode").getAsInt(), 0);
                    }
                });
    }
}
