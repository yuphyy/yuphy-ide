// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.array;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.api.ModelConnection;
import yuphy.engine.api.Role;
import yuphy.engine.api.TeamSetup;
import yuphy.engine.testing.FakeHost;
import yuphy.engine.testing.FakeMcp;
import yuphy.engine.testing.FakeProvider;
import yuphy.engine.testing.Lab;

import java.util.List;

public final class TeamConsentTest {
    private TeamConsentTest() {}

    public static void run() {
        test(
                "MCP: continuing a worker cannot restore a revoked chat grant",
                () -> {
                    try (Lab l = new Lab();
                            FakeProvider worker = new FakeProvider(0)) {
                        l.host.mcp = "{\"shop\":" + FakeMcp.settings("modern", "") + "}";
                        l.access("ask");
                        var coder =
                                new Role("w", "Coder", Role.WORK, "Implement", "Code", "b", "", "");
                        var reviewer =
                                new Role("r", "Review", Role.REVIEW, "", "Check", "", "", "");
                        l.host.connections.put(
                                "b",
                                new ModelConnection(
                                        FakeHost.config(worker.url(), "worker-model", "full"),
                                        () -> "fixture"));
                        l.host.team = new TeamSetup(List.of(coder, reviewer), 0);
                        l.answer = "always";
                        l.api.then(
                                calls(
                                        "Delegate",
                                        args(
                                                "agent",
                                                "Coder",
                                                "title",
                                                "Data",
                                                "task",
                                                "lookup",
                                                "accept",
                                                array("received"))),
                                text("Task on hold"));
                        worker.then(calls("mcp__shop__find", "{}"), text("Data"));
                        l.ask("query");
                        same(l.asked.size(), 1);
                        has(worker.sent(1), "найдено");
                        String id = Handover.unfinished(l.base).getFirst().split(":")[0];
                        l.answer = "no";
                        l.api.then(calls("mcp__shop__find", "{}"), text("ok"));
                        l.ask("Use the same grant");
                        same(l.asked.size(), 1);
                        has(l.api.sent(1), "найдено");
                        l.access("read");
                        l.api.then(text("hold"));
                        l.ask("hold");
                        l.access("ask");
                        l.api.then(
                                calls(
                                        "Delegate",
                                        args(
                                                "agent",
                                                "Coder",
                                                "title",
                                                "Data",
                                                "task",
                                                "lookup",
                                                "continue",
                                                id)),
                                text("end"));
                        worker.then(calls("mcp__shop__find", "{}"), text("Data"));
                        l.ask("continue");
                        same(l.asked.size(), 2);
                        has(worker.sent(1), "did not allow");
                        l.api.then(calls("mcp__shop__find", "{}"), text("ok"));
                        l.ask("Check lead");
                        same(l.asked.size(), 3);
                        has(l.api.sent(1), "did not allow");
                    }
                });
    }
}
