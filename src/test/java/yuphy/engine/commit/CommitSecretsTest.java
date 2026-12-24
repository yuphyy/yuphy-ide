// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.commit;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.Fixtures.git;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.git.GitStyle;
import yuphy.engine.testing.Lab;

import java.util.List;

public final class CommitSecretsTest {
    private CommitSecretsTest() {}

    public static void run() {
        test(
                "secrecy: local commit request masks recent subjects and long diff lines",
                () -> {
                    try (Lab lab = new Lab()) {
                        git(lab, "init", "-q", "-b", "main");
                        git(lab, "commit", "--allow-empty", "-qm", "ordinary subject");
                        git(lab, "commit", "--allow-empty", "-qm", "password=Blossom72River");
                        lab.api.then(text("Update rules"));
                        List<FileChange> changes =
                                List.of(
                                        new FileChange(
                                                "config",
                                                null,
                                                null,
                                                "first line\n"
                                                        + "n ".repeat(1030)
                                                        + "sk-12345678901234567890xyz\nlast line\n",
                                                false),
                                        new FileChange(
                                                "renamed.cfg",
                                                ".env",
                                                "raw-private-value",
                                                "different-value",
                                                false));
                        CommitWriter.write(
                                lab.host,
                                lab.host.connection(null),
                                GitStyle.DEFAULT,
                                lab.base,
                                "main",
                                "",
                                changes,
                                lab.cancel);
                        String request = lab.api.sent(1);
                        has(request, "ordinary subject");
                        has(request, "first line");
                        has(request, "last line");
                        hasNot(request, "12345678901234567890xyz");
                        hasNot(request, "Blossom72River");
                        hasNot(request, "raw-private-value");
                        hasNot(request, "different-value");
                    }
                });
        test(
                "secrecy: a commit draft keeps ordinary lines in JSON and plain replies",
                () -> {
                    try (Lab lab = new Lab()) {
                        GitStyle style = new GitStyle("", "", GitStyle.TASK, "en", true, "");
                        String body = "before-body\npassword=Stone945Brook\nafter-body";
                        lab.api.then(
                                text(
                                        args(
                                                "message",
                                                "Update rules",
                                                "body",
                                                body + "\n" + lab.host.apiKey)));
                        String model =
                                CommitWriter.write(
                                        lab.host,
                                        lab.host.connection(null),
                                        style,
                                        lab.base,
                                        "main",
                                        "",
                                        List.of(),
                                        lab.cancel);
                        String bb =
                                CommitWriter.write(
                                        lab.host,
                                        prompt -> "Update rules\n\n" + body,
                                        style,
                                        lab.base,
                                        "main",
                                        "",
                                        List.of());
                        for (String draft : List.of(model, bb)) {
                            has(draft, "Update rules");
                            hasNot(draft, lab.host.apiKey);
                            has(draft, "before-body");
                            has(draft, "after-body");
                            hasNot(draft, "Stone945Brook");
                        }
                    }
                });
    }
}
