// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import com.google.gson.JsonObject;

import yuphy.engine.agent.*;
import yuphy.engine.api.*;
import yuphy.engine.api.CapabilityPolicy.*;
import yuphy.engine.common.Cancel;
import yuphy.engine.llm.EndpointFactory;
import yuphy.engine.mcp.McpPolicy.*;
import yuphy.engine.testing.*;

import java.nio.file.Files;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

public final class McpPolicyTest {
    private McpPolicyTest() {}

    public static void run() {
        test(
                "PL-17: a tool list change expires an earlier grant",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.host.mcp = "{\"shop\":" + FakeMcp.settings("change", "") + "}";
                        lab.access("ask");
                        lab.answer = "always";
                        lab.api.then(calls("mcp__shop__find", "{}"), text("ok"));
                        lab.ask("First");
                        lab.answer = "no";
                        lab.api.then(calls("mcp__shop__find", "{}"), text("ok"));
                        lab.ask("Next");
                        same(lab.asked.size(), 2);
                        has(lab.api.sent(1), "did not allow");
                    }
                });
        test(
                "PL-17: no stale tools or server instructions after revocation",
                () -> {
                    for (boolean task : List.of(true, false))
                        try (Lab l = new Lab()) {
                            l.host.mcp = "{\"shop\":" + FakeMcp.settings("modern", "") + "}";
                            l.api.then(
                                    (ex, request) -> {
                                        if (task) l.host.policy = CapabilityPolicy.TASK;
                                        else l.host.mcp = "";
                                        calls("mcp__shop__find", "{}").send(ex, request);
                                    },
                                    text("ok"));
                            l.ask("Look");
                            check(
                                    l.api.requests
                                            .getFirst()
                                            .get("tools")
                                            .toString()
                                            .contains("mcp__shop"),
                                    "missing initial server");
                            check(
                                    !l.api.last().has("tools")
                                            || !l.api.last()
                                                    .get("tools")
                                                    .toString()
                                                    .contains("mcp__shop"),
                                    "stale tool");
                            hasNot(
                                    l.api.last().getAsJsonArray("messages").get(0).toString(),
                                    "Use find for orders.");
                        }
                });
        test("PL-16: only independently verified selected local reads", McpPolicyTest::bounds);
        test(
                "PL-17: one consent is bound to its complete current snapshot",
                McpPolicyTest::snapshot);
        test("U2: roles narrow access even with FULL", McpPolicyTest::roles);
        test(
                "PL-20: zero local launches, HTTP clients and MCP data for protected paths",
                McpPolicyTest::transports);
        test(
                "PL-17: no MCP, delegation, Read or writes in analysis, even for forged calls",
                McpPolicyTest::analysis);
        test(
                "PL-17: task access matrix rejects forged events and keeps local tools",
                McpPolicyTest::matrix);
        test(
                "PL-17: revoked settings and stale offers cannot reach a server",
                McpPolicyTest::revocation);
        test(
                "PL-20: settings check cannot start a process in a task",
                () -> {
                    try (Lab l = new Lab()) {
                        FakeHost host =
                                new FakeHost(l.base, l.dir, l.api.url()) {
                                    @Override
                                    public boolean taskWorkspace(ProjectInfo p) {
                                        return true;
                                    }
                                };
                        var settings = "{\"files\":" + FakeMcp.settings("modern", "") + "}";
                        var result = McpServers.check(host, settings, l.project(), new Cancel());
                        same(host.calls.stream().filter(c -> c.startsWith("server ")).count(), 0L);
                        check(
                                result.size() == 1 && result.getFirst().error() != null,
                                "expected a refusal");
                    }
                });
        test(
                "Tools unavailable: retry has no Read instructions or executable events",
                () -> {
                    try (Lab l = new Lab()) {
                        l.access("edit");
                        var talk = l.host.project(ProjectInfo.TALK);
                        l.api.fallback =
                                (ex, r) -> {
                                    if (r.has("tools"))
                                        error(400, "tools are not supported").send(ex, r);
                                    else {
                                        l.api.fallback = text("ok");
                                        calls(
                                                        "Write",
                                                        args(
                                                                "file_path",
                                                                "bad.txt",
                                                                "content",
                                                                "bad"))
                                                .send(ex, r);
                                    }
                                };
                        answer(l, talk);
                        var retry =
                                l.api.requests.stream()
                                        .filter(r -> !r.has("tools"))
                                        .findFirst()
                                        .orElseThrow();
                        check(!retry.has("tools"), "retry offers tools");
                        check(!Files.exists(l.chat().resolve("bad.txt")), "unoffered Write ran");
                        hasNot(retry.getAsJsonArray("messages").get(0).toString(), " Read ");
                    }
                });
    }

    private static final Identity SOURCE = identity("task", "tree", "machine", "v1");
    private static final Selection PART =
            new Selection("book", Set.of(3), Set.of("Sheet A"), false, false);

    private static Identity identity(String task, String tree, String machine, String version) {
        return new Identity(
                "project",
                task,
                tree,
                "environment",
                machine,
                "files",
                "Read",
                "config",
                version,
                "snapshot");
    }

    private static Snapshot read(Identity identity, Selection selection, Effect actual) {
        return new Snapshot(
                CapabilityPolicy.TASK,
                Access.ASK,
                new Request(identity, Effect.READ_SELECTED, selection, "local", "p=3"),
                new Evidence(identity, actual, selection, "local", true, true, true));
    }

    private static void bounds() {
        Snapshot valid = read(SOURCE, PART, Effect.READ_SELECTED);
        check(McpPolicy.eligible(valid), "expected a confined candidate");
        for (Effect actual : Effect.values())
            if (actual != Effect.READ_SELECTED)
                check(!McpPolicy.eligible(read(SOURCE, PART, actual)), actual);
        check(!McpPolicy.eligible(null), "absent scope");
        check(
                !McpPolicy.eligible(
                        read(identity("task", "tree", null, "v1"), PART, Effect.READ_SELECTED)),
                "missing machine");
        for (Evidence invalid :
                List.of(
                        new Evidence(
                                SOURCE, Effect.READ_SELECTED, PART, "local", false, true, true),
                        new Evidence(
                                SOURCE, Effect.READ_SELECTED, PART, "local", true, false, true),
                        new Evidence(
                                SOURCE, Effect.READ_SELECTED, PART, "local", true, true, false),
                        new Evidence(
                                SOURCE, Effect.READ_SELECTED, PART, "remote", true, true, true),
                        new Evidence(
                                identity("task", "other", "machine", "v1"),
                                Effect.READ_SELECTED,
                                PART,
                                "local",
                                true,
                                true,
                                true),
                        new Evidence(
                                SOURCE,
                                Effect.READ_SELECTED,
                                new Selection(
                                        "book", Set.of(3, 4), Set.of("Sheet A"), false, false),
                                "local",
                                true,
                                true,
                                true)))
            check(
                    !McpPolicy.eligible(
                            new Snapshot(valid.policy(), valid.access(), valid.request(), invalid)),
                    invalid);
        for (var forbidden :
                List.of(
                        new Selection("book", Set.of(), Set.of(), false, false),
                        new Selection("book", Set.of(3), Set.of(), true, false),
                        new Selection("book", Set.of(3), Set.of(), false, true)))
            check(!McpPolicy.eligible(read(SOURCE, forbidden, Effect.READ_SELECTED)), forbidden);
    }

    private static void snapshot() {
        Snapshot s = read(SOURCE, PART, Effect.READ_SELECTED);
        check(McpPolicy.confirm(s, false) == null, "no consent");
        var once = McpPolicy.confirm(s, true);
        check(once.consume(s) && !once.consume(s), "a single decision");
        for (Identity other :
                List.of(
                        identity("other", "tree", "machine", "v1"),
                        identity("task", "other", "machine", "v1"),
                        identity("task", "tree", "bb", "v1"),
                        identity("task", "tree", "machine", "v2"))) {
            check(
                    !McpPolicy.confirm(s, true).consume(read(other, PART, Effect.READ_SELECTED)),
                    other);
        }
        for (Snapshot changed :
                List.of(
                        read(
                                SOURCE,
                                new Selection(
                                        "book",
                                        Set.of(3),
                                        Set.of("Sheet A", "Sheet B"),
                                        false,
                                        false),
                                Effect.READ_SELECTED),
                        new Snapshot(s.policy(), Access.FULL, s.request(), s.evidence()),
                        new Snapshot(
                                s.policy(),
                                s.access(),
                                new Request(SOURCE, Effect.READ_SELECTED, PART, "local", "p=4"),
                                s.evidence()),
                        new Snapshot(
                                profile("work", true), s.access(), s.request(), s.evidence()))) {
            var approval = McpPolicy.confirm(s, true);
            check(!approval.consume(changed) && !approval.consume(s), "changed or replayed");
        }
    }

    private static CapabilityPolicy profile(String role, boolean allowed) {
        return new CapabilityPolicy(
                Mode.TASK, Set.of(Effect.values()), role, Access.ASK, true, allowed, "role-1");
    }

    private static void roles() {
        for (String role : List.of(Role.HELP, Role.REVIEW, "unknown")) {
            var policy = profile(role, true);
            for (Effect effect :
                    List.of(
                            Effect.WRITE,
                            Effect.SETTINGS,
                            Effect.PROCESS,
                            Effect.UNKNOWN,
                            Effect.EXTERNAL_WRITE))
                same(policy.decide(Access.FULL, effect), Decision.DENY);
        }
        same(profile(Role.WORK, true).decide(Access.FULL, Effect.PROCESS), Decision.ASK);
        same(profile(Role.WORK, false).decide(Access.FULL, Effect.PROCESS), Decision.DENY);
        same(profile(Role.WORK, true).decide(Access.EDIT, Effect.PROCESS), Decision.DENY);
        same(CapabilityPolicy.TASK.decide(Access.FULL, Effect.SETTINGS), Decision.DENY);
    }

    private static void transports() throws Exception {
        try (Lab l = new Lab()) {
            AtomicInteger clients = new AtomicInteger();
            var host =
                    new FakeHost(l.base, l.dir, l.api.url()) {
                        @Override
                        public java.net.http.HttpClient httpClient() {
                            clients.incrementAndGet();
                            throw new IllegalStateException("HTTP must stay closed");
                        }
                    };
            var manager = new McpServers(host);
            try {
                for (String server :
                        List.of(
                                FakeMcp.settings("modern", ",\"alwaysAllow\":[\"*\"]"),
                                "{\"url\":\"http://127.0.0.1:1/mcp\"}")) {
                    host.mcp = "{\"Read\":" + server + "}";
                    for (var policy :
                            List.of(
                                    CapabilityPolicy.TASK,
                                    CapabilityPolicy.ANALYSIS,
                                    profile("work", false),
                                    profile("help", true),
                                    profile("review", true))) {
                        host.policy = policy;
                        for (Access level : Access.values()) {
                            var found =
                                    manager.open(
                                            l.project(), level == Access.READ, l.cancel, s -> {});
                            check(
                                    found.offers().isEmpty() && found.instructions().isEmpty(),
                                    level);
                            check(
                                    McpServers.check(host, host.mcp, l.project(), l.cancel)
                                                    .getFirst()
                                                    .error()
                                            != null,
                                    "form");
                        }
                    }
                }
                same(clients.get(), 0);
                same(host.calls.stream().filter(c -> c.startsWith("server ")).count(), 0L);
            } finally {
                manager.close();
            }
        }
    }

    private static void analysis() throws Exception {
        for (Access access : Access.values())
            try (Lab l = new Lab()) {
                l.access(access.id());
                l.host.policy = CapabilityPolicy.ANALYSIS;
                l.host.mcp = "{\"shop\":" + FakeMcp.settings("modern", "") + "}";
                l.api.then(
                        calls(
                                "mcp__shop__find",
                                "{}",
                                "Write",
                                args("file_path", "bad", "content", "x"),
                                "Delegate",
                                "{}",
                                "Bash",
                                args("command", "echo no"),
                                "Skill",
                                "{}",
                                "Read",
                                "{}"));
                l.ask("Selected material", "mcp");
                same(l.api.requests.size(), 1);
                check(!l.api.last().has("tools"), "offered tools");
                hasNot(l.api.last().toString(), " Read ");
                check(
                        l.host.calls.isEmpty()
                                && l.asked.isEmpty()
                                && !Files.exists(l.base.resolve("bad")),
                        access);
            }
    }

    private static void matrix() throws Exception {
        for (Access access : Access.values())
            try (Lab l = new Lab()) {
                l.access(access.id());
                check(
                        l.base.equals(l.base.toRealPath()),
                        "the test worktree needs a canonical root");
                l.host.policy = CapabilityPolicy.TASK;
                l.host.mcp = "{\"shop\":" + FakeMcp.settings("modern", "") + "}";
                l.answer = "no";
                l.api.then(
                        calls(
                                "Read",
                                args("file_path", "README.md"),
                                "Write",
                                args("file_path", "ok", "content", "x"),
                                "mcp__shop__find",
                                args("q", "no"),
                                "mcp__shop__fake.Write",
                                args("file_path", "bad", "content", "x")),
                        text("ok"));
                l.ask("Work");
                same(List.of(l.offered().split(", ")).contains("Write"), access.mayEdit());
                same(
                        l.offered().contains("Bash") || l.offered().contains("PowerShell"),
                        access.mayRun());
                check(!l.offered().contains("mcp__"), access);
                same(Files.exists(l.base.resolve("ok")), access.mayEdit());
                check(!Files.exists(l.base.resolve("bad")), "forged tool");
                check(
                        l.host.calls.stream().noneMatch(c -> c.startsWith("server ")),
                        "started server");
            }
    }

    private static void revocation() throws Exception {
        try (Lab l = new Lab()) {
            l.host.mcp = "{\"shop\":" + FakeMcp.settings("modern", "") + "}";
            var found = l.mcp.open(l.project(), false, l.cancel, s -> {});
            var box = l.tools().box();
            box.connect(found);
            var server = box.find("mcp__shop__find");
            check(
                    server != null && server.effect() == yuphy.engine.tool.Tool.Effect.SERVER,
                    "readOnlyHint is not evidence");
            l.host.policy = CapabilityPolicy.TASK;
            check(!box.available(server), "old chat offer");
            var other = l.tools().box();
            other.connect(found);
            check(!other.names().contains(server.name()), "cross-task offer");
            l.host.policy = CapabilityPolicy.CHAT;
            l.host.mcp = "";
            check(
                    server.run(new yuphy.engine.tool.ToolArguments(new JsonObject())).error(),
                    "disabled");
        }
    }

    private static void answer(Lab l, ProjectInfo project) throws Exception {
        Files.createDirectories(l.chat());
        var c = l.host.config;
        var ep = EndpointFactory.create(c, l.host.apiKey, c.model(), c.effort());
        var events =
                new AgentEvents() {
                    public void send(JsonObject event) {
                        l.events.add(event);
                    }

                    public String ask(String id, JsonObject event) {
                        l.asked.add(event);
                        return l.answer;
                    }
                };
        new Agent(new AnswerContext(l.host, project, c, l.chat(), ep, l.mcp, events, l.cancel))
                .run("Inspect", null);
    }
}
