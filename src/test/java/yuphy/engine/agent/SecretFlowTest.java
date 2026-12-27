// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.agent;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.api.Role;
import yuphy.engine.api.TeamSetup;
import yuphy.engine.testing.Lab;

import java.nio.file.Files;
import java.util.List;

/** Inspect the requests received by the provider, including the next turn of the chat. */
public final class SecretFlowTest {
    private SecretFlowTest() {}

    private static void clean(String text, String... markers) {
        for (String marker : markers)
            check(!text.contains(marker), "a protected value escaped: " + marker);
    }

    public static void run() {
        test(
                "secrecy: short local keys leave ordinary words readable",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.host.apiKey = "k";
                        lab.api.then(error(403, "bad key for Docker: k"));
                        String message = lab.fails("Check").getMessage();
                        has(message, "bad key for Docker: ***");
                    }
                });
        test(
                "secrecy: command output and failure keep ordinary lines and exit code",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.access("full");
                        lab.write(
                                "diagnosis.txt",
                                "before-command\nAPI_TOKEN=Night72Bridge\n"
                                        + "sk-12345678901234567890abc\nafter-command\n");
                        lab.api.then(
                                calls("Bash", args("command", "cat diagnosis.txt; exit 7")),
                                text("Done."),
                                text("Next."));
                        lab.ask("Diagnose");
                        String result = lab.api.sent(1);
                        has(result, "before-command");
                        has(result, "after-command");
                        has(result, "(exit code 7)");
                        String events = lab.events.toString();
                        has(events, "after-command");
                        lab.ask("Again");
                        has(lab.api.last().toString(), "before-command");
                        clean(
                                lab.api.requests.toString(),
                                "Night72Bridge",
                                "12345678901234567890abc");
                        clean(events, "Night72Bridge", "12345678901234567890abc");
                        clean(
                                Files.readString(lab.chat().resolve(".agent/history.json")),
                                "Night72Bridge",
                                "12345678901234567890abc");
                    }
                });
        test(
                "secrecy: command output hides an opaque provider key before live and history cuts",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.access("full");
                        String first = "Opaque77", second = "Winter95";
                        lab.host.apiKey = first + second;
                        StringBuilder line = new StringBuilder("starting-");
                        // Cross both detail and model cuts, then the live console chunk boundary.
                        for (int cut : List.of(4000, 10000, 64 * 1024)) {
                            line.append("x".repeat(cut - first.length() - line.length()));
                            line.append(lab.host.apiKey);
                        }
                        String oversized =
                                "oversized-start" + "x".repeat(5 * 1024 * 1024) + "oversized-end";
                        lab.write("output.txt", line + "\n" + oversized + "\nfinished");
                        lab.api.then(
                                calls("Bash", args("command", "cat output.txt")), text("Done."));
                        lab.ask("Check output");
                        for (String result :
                                List.of(
                                        lab.host.output.toString(),
                                        lab.events.toString(),
                                        lab.api.sent(1),
                                        Files.readString(
                                                lab.chat().resolve(".agent/history.json")))) {
                            check(
                                    !result.contains(first) && !result.contains(second),
                                    "partial command key");
                            check(!result.contains("oversized-"), "fragment of an unbounded line");
                            check(
                                    result.contains("starting-") && result.contains("finished"),
                                    "ordinary text");
                        }
                        check(lab.host.output.toString().contains("***"), "missing live redaction");
                    }
                });
        test(
                "secrecy: hiding a local provider key keeps private key delimiters effective",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.access("full");
                        lab.host.apiKey = "PRIVATE";
                        lab.write(
                                "output.txt",
                                "-----BEGIN PRIVATE KEY-----\n"
                                        + "HiddenBody74\n"
                                        + "-----END PRIVATE KEY-----\n"
                                        + "ready\n");
                        lab.api.then(
                                calls("Bash", args("command", "cat output.txt")), text("Done."));
                        lab.ask("Check output");
                        for (String result :
                                List.of(
                                        lab.host.output.toString(),
                                        lab.events.toString(),
                                        lab.api.sent(1))) {
                            check(
                                    !result.contains("HiddenBody74") && result.contains("ready"),
                                    "command privacy");
                        }
                    }
                });
        test(
                "secrecy: read and grep protect numbered fragments and private key interiors",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.write(
                                "app.cfg",
                                "first\n"
                                        + "-----BEGIN PRIVATE KEY-----\n"
                                        + "OpaqueInside72\n"
                                        + "-----END PRIVATE KEY-----\n"
                                        + "ordinary-rule\n"
                                        + "api_key=Forest72Gate\n"
                                        + "last-rule\n");
                        lab.api.then(
                                calls(
                                        "Read",
                                        args("file_path", "app.cfg", "offset", 3, "limit", 5),
                                        "Grep",
                                        args(
                                                "pattern",
                                                "ordinary-rule",
                                                "context",
                                                3,
                                                "path",
                                                "app.cfg")),
                                text("Read."));
                        lab.ask("Find");
                        for (int n : List.of(1, 2)) {
                            has(lab.api.sent(n), "ordinary-rule");
                            has(lab.api.sent(n), "last-rule");
                            clean(lab.api.sent(n), "OpaqueInside72", "Forest72Gate");
                        }
                    }
                });
        test(
                "secrecy: read and grep do not disclose the contents of secret files",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.write(".env.local", "mode=HiddenFileValue\n");
                        lab.write(".env.example", "mode=visible-setting\n");
                        lab.api.then(
                                calls(
                                        "Read",
                                        args("file_path", ".env.local"),
                                        "Grep",
                                        args("pattern", "mode", "path", ".env.local"),
                                        "Read",
                                        args("file_path", ".env.example")),
                                text("Read."));
                        lab.ask("Find");
                        has(lab.api.sent(1), "visible-setting");
                        clean(lab.api.last().toString(), "HiddenFileValue");
                    }
                });
        test(
                "secrecy: provider errors are masked before clipping",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.api.then(
                                error(
                                        403,
                                        "request refused\\npassword=River951Bank\\n"
                                                + "see trace\\n"
                                                + lab.host.apiKey));
                        String message = lab.fails("Check").getMessage();
                        has(message, "request refused");
                        has(message, "see trace");
                        clean(message, "River951Bank", lab.host.apiKey);
                    }
                });
        test(
                "secrecy: an echoed key at the error length limit leaves no prefix",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.host.apiKey = "Echoed9Willow";
                        lab.api.then(error(403, "a".repeat(1194) + " " + lab.host.apiKey));
                        clean(
                                lab.fails("Check again").getMessage(),
                                lab.host.apiKey.substring(0, 5));
                    }
                });
        test(
                "secrecy: a report and command facts stay clean for the reviewer and lead",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.host.team =
                                new TeamSetup(
                                        List.of(
                                                new Role(
                                                        "w", "Worker", Role.WORK, "", "", "", "",
                                                        ""),
                                                new Role(
                                                        "r",
                                                        "Checker",
                                                        Role.REVIEW,
                                                        "",
                                                        "",
                                                        "",
                                                        "",
                                                        "")),
                                        0);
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
                                calls(
                                        "Bash",
                                        args(
                                                "command",
                                                "echo report-ready\nTOKEN=Orchid728Valley")),
                                text("worker note\nsecret=\"Winter72Dune\"\nworker done"),
                                text("review note\npassword=April72Dawn\nVERDICT: ACCEPT"),
                                text("Done."));
                        lab.ask("Check");
                        String id = lab.step("Worker", "ok").get("taskId").getAsString();
                        String report = lab.read(Handover.DIR + "/" + id + "/" + Handover.FILE);
                        String review = lab.api.requests.get(3).toString();
                        String lead = lab.api.sent(1);
                        for (String part : List.of(report, review, lead)) {
                            has(part, "worker note");
                            has(part, "worker done");
                        }
                        has(report, "echo report-ready");
                        has(report, "review note");
                        has(lead, "review note");
                        has(lead, "work is accepted");
                        clean(report, "Winter72Dune", "April72Dawn", "Orchid728Valley");
                        clean(
                                lab.api.requests.toString(),
                                "Winter72Dune",
                                "April72Dawn",
                                "Orchid728Valley");
                        clean(
                                lab.events.toString(),
                                "Winter72Dune",
                                "April72Dawn",
                                "Orchid728Valley");
                    }
                });
        test(
                "secrecy: edits keep their bytes locally but not in the review or repeated calls",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.host.team =
                                new TeamSetup(
                                        List.of(
                                                new Role(
                                                        "w", "Worker", Role.WORK, "", "", "", "",
                                                        ""),
                                                new Role(
                                                        "r",
                                                        "Checker",
                                                        Role.REVIEW,
                                                        "",
                                                        "",
                                                        "",
                                                        "",
                                                        "")),
                                        0);
                        lab.access("full");
                        String content = "normal-before\nTOKEN=Valley72Snow\nnormal-after\n";
                        lab.api.then(
                                calls(
                                        "Delegate",
                                        args(
                                                "agent", "Worker", "title", "Setup", "task",
                                                "Set up")),
                                calls("Write", args("file_path", "app.cfg", "content", content)),
                                text("Written."),
                                text("VERDICT: ACCEPT"),
                                text("Done."));
                        lab.ask("Set up");
                        same(lab.read("app.cfg"), content);
                        String replay = lab.api.requests.get(2).toString();
                        has(replay, "normal-before");
                        has(replay, "normal-after");
                        String review = lab.api.requests.get(3).toString();
                        has(review, "normal-before");
                        has(review, "normal-after");
                        clean(review, "Valley72Snow");
                        clean(lab.api.requests.toString(), "Valley72Snow");
                        clean(lab.events.toString(), "Valley72Snow");
                    }
                });
        test(
                "secrecy: replayed tool results never put the provider key into the request body",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.host.apiKey = "Opaque77Willow";
                        lab.write(
                                "result.txt",
                                "connection failed: " + lab.host.apiKey + "\nretry later\n");
                        lab.api.then(calls("Read", args("file_path", "result.txt")), text("Read."));
                        lab.ask("Check");
                        has(lab.api.sent(1), "retry later");
                        same(
                                lab.api.headers.get(1).getFirst("Authorization"),
                                "Bearer " + lab.host.apiKey);
                        clean(lab.api.last().toString(), lab.host.apiKey);
                        clean(
                                Files.readString(lab.chat().resolve(".agent/history.json")),
                                lab.host.apiKey);
                    }
                });
        test(
                "secrecy: handover masks the brief and a later user edit before reuse",
                () -> {
                    try (Lab lab = new Lab()) {
                        Handover file =
                                Handover.create(
                                        lab.base,
                                        "Setup",
                                        "keep-brief\nTOKEN=North7Hills",
                                        List.of("pass the checks"),
                                        "context line");
                        clean(Files.readString(file.file), "North7Hills");
                        Files.writeString(
                                file.file, file.text() + "extra line\npassword=Summer72Lake\n");
                        Handover next = Handover.open(lab.base, file.id);
                        has(next.everything(), "keep-brief");
                        has(next.everything(), "extra line");
                        clean(next.everything(), "Summer72Lake");
                    }
                });
    }
}
