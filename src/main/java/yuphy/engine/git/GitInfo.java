// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.git;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.process.ProcessLauncher;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Timer;
import java.util.TimerTask;

/**
 * Asks git about a repository for /why and /conflicts. Only looks: nothing here changes the
 * repository.
 */
public final class GitInfo {
    /**
     * @param problem what to tell the user when there is nothing to ask the model about, or null
     */
    public record Facts(String text, String problem) {
        static Facts none(String problem) {
            return new Facts("", problem);
        }
    }

    private static final int SECONDS = 20;
    private static final int MAX_OUTPUT = 2_000_000;

    private final ProcessLauncher launcher;
    private final Path base;
    private final Cancel cancel;

    public GitInfo(ProcessLauncher launcher, Path base, Cancel cancel) {
        this.launcher = launcher;
        this.base = base.toAbsolutePath().normalize();
        this.cancel = cancel;
    }

    /**
     * Who has written the lines a request speaks of, when and with what words.
     *
     * @param request for example "src/App.java:10-20"
     */
    public Facts why(String request) {
        String problem = problem();
        return problem == null ? new CodeHistory(this, base).of(request) : Facts.none(problem);
    }

    /** What both sides of a merge have changed in the files that git could not merge. */
    public Facts conflicts() {
        String problem = problem();
        return problem == null ? new MergeConflicts(this, base).facts() : Facts.none(problem);
    }

    /** Output of a command that only reads, or null when it has failed. */
    String run(String... args) {
        cancel.check();
        List<String> cmd =
                new ArrayList<>(
                        List.of(
                                Git.program(),
                                "--no-pager",
                                "--no-optional-locks",
                                "-c",
                                "core.quotepath=false",
                                "-c",
                                "color.ui=false"));
        cmd.addAll(List.of(args));
        Process p;
        try {
            p = launcher.start(cmd, base);
            p.getOutputStream().close();
        } catch (IOException e) {
            return null;
        }
        Runnable stop = p::destroyForcibly;
        cancel.onCancel(stop);
        Timer limit = new Timer("git", true);
        limit.schedule(
                new TimerTask() {
                    @Override
                    public void run() {
                        p.destroyForcibly();
                    }
                },
                SECONDS * 1000L);
        try (InputStream in = p.getInputStream()) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) if (out.size() < MAX_OUTPUT) out.write(b, 0, n);
            int code = p.waitFor();
            cancel.check();
            return code == 0 ? out.toString(StandardCharsets.UTF_8).replace("\r\n", "\n") : null;
        } catch (IOException e) {
            cancel.check();
            return null;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            limit.cancel();
            cancel.remove(stop);
        }
    }

    /** Why git cannot be asked, or null. */
    private String problem() {
        String inside = run("rev-parse", "--is-inside-work-tree");
        if (inside != null && inside.strip().equals("true")) return null;
        return run("--version") == null
                ? Lang.t(
                        "The git program was not found. Install it or add it to PATH.",
                        "Не нашёл программу git. Установите её или добавьте в PATH.")
                : Lang.t(
                        "The project is not under git, so its code has no history.",
                        "Проект не под git, поэтому истории у кода нет.");
    }
}
