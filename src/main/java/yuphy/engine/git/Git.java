// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.git;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Platform;
import yuphy.engine.process.ProcessLauncher;
import yuphy.engine.process.Shell;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InterruptedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;

/** Runs git in a folder. */
public final class Git {
    private static final List<String> PLAIN_OUTPUT =
            List.of("--no-pager", "-c", "core.quotepath=false", "-c", "color.ui=false");
    private static final int MAX_OUTPUT = 32 * 1024 * 1024;

    /**
     * @param code exit code, -1 when the program could not be started or was stopped
     */
    public record Out(int code, String text) {
        public boolean ok() {
            return code == 0;
        }
    }

    /** What a git command has given, byte for byte. */
    public record Raw(int code, byte[] out, String err) {
        public boolean ok() {
            return code == 0;
        }

        public String text() {
            return new String(out, StandardCharsets.UTF_8);
        }
    }

    private final ProcessLauncher launcher;

    public Git(ProcessLauncher launcher) {
        this.launcher = launcher;
    }

    /** git.exe is not always in PATH on Windows, but it stands next to Git Bash. */
    public static String program() {
        String bash = Platform.WINDOWS ? Shell.gitBash(System.getenv()) : null;
        if (bash == null) return "git";
        Path exe = Path.of(bash).getParent().getParent().resolve("cmd").resolve("git.exe");
        return Files.isRegularFile(exe) ? exe.toString() : "git";
    }

    private static List<String> command(List<String> options, String... args) {
        List<String> all = new ArrayList<>(List.of(program()));
        all.addAll(PLAIN_OUTPUT);
        all.addAll(options);
        all.addAll(List.of(args));
        return all;
    }

    /** Any quick git command. */
    public Out run(Path dir, String... args) {
        return runWithInput(dir, null, args);
    }

    /** The same; {@code input} goes to its standard input. */
    public Out runWithInput(Path dir, String input, String... args) {
        try {
            Process p = launcher.start(command(List.of(), args), dir);
            try (var to = p.getOutputStream()) {
                if (input != null) to.write(input.getBytes(StandardCharsets.UTF_8));
            } catch (IOException ignored) {
                // git has ended without reading: its answer tells why
            }
            try (InputStream in = p.getInputStream()) {
                String text = Shell.decode(in.readNBytes(MAX_OUTPUT));
                return new Out(p.waitFor(), text);
            }
        } catch (IOException e) {
            return new Out(-1, String.valueOf(e.getMessage()));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return new Out(-1, "");
        }
    }

    /** A git command with variables of its own; its output is not touched. */
    public Raw raw(Path dir, Map<String, String> env, byte[] input, String... args)
            throws IOException {
        return rawCancellable(dir, env, input, new Cancel(), args);
    }

    /** As in raw, including NUL-separated paths, but a caller may stop a long listing. */
    public Raw rawCancellable(
            Path dir, Map<String, String> env, byte[] input, Cancel cancel, String... args)
            throws IOException {
        cancel.check();
        Map<String, String> all = new HashMap<>(env);
        all.put("LANGUAGE", "en");
        Process p =
                launcher.startSeparate(
                        command(List.of("-c", "core.safecrlf=false", "-c", "gc.auto=0"), args),
                        all,
                        dir);
        // both ends must move at once, or a long answer would block a long question
        background(
                "git input",
                () -> {
                    try (var to = p.getOutputStream()) {
                        if (input != null) to.write(input);
                    } catch (IOException ignored) {
                        // git has ended without reading: its answer tells why
                    }
                });
        ByteArrayOutputStream err = new ByteArrayOutputStream();
        Thread errors = background("git errors", () -> read(p.getErrorStream(), err));
        Runnable stop = p::destroyForcibly;
        cancel.onCancel(stop);
        try (InputStream in = p.getInputStream()) {
            byte[] out = in.readAllBytes();
            int code = p.waitFor();
            cancel.check();
            errors.join(2000);
            return new Raw(code, out, Shell.decode(err.toByteArray()).strip());
        } catch (InterruptedException e) {
            p.destroyForcibly();
            Thread.currentThread().interrupt();
            throw new InterruptedIOException();
        } finally {
            cancel.remove(stop);
        }
    }

    /**
     * A git command that talks to a server or waits for something: it can be stopped, does not last
     * for ever and does not ask for a password in a terminal that nobody sees. Its messages are in
     * English, whatever the language of the system.
     */
    public Out runCancellable(Path dir, Cancel cancel, int seconds, String... args) {
        cancel.check();
        Process p;
        try {
            p =
                    launcher.startSeparate(
                            command(List.of("-c", "core.editor=true"), args),
                            Map.of("GIT_TERMINAL_PROMPT", "0", "LANGUAGE", "en"),
                            dir);
            p.getOutputStream().close();
        } catch (IOException e) {
            return new Out(-1, String.valueOf(e.getMessage()));
        }
        Runnable stop =
                () -> {
                    p.descendants().forEach(ProcessHandle::destroyForcibly);
                    p.destroyForcibly();
                };
        boolean[] late = new boolean[1];
        Timer limit = new Timer("git", true);
        limit.schedule(
                new TimerTask() {
                    @Override
                    public void run() {
                        late[0] = true;
                        stop.run();
                    }
                },
                seconds * 1000L);
        cancel.onCancel(stop);
        try {
            Out out = readBoth(p);
            cancel.check();
            return late[0]
                    ? new Out(
                            -1,
                            Lang.t(
                                    "git did not answer in time and was stopped.",
                                    "git не ответил вовремя и был остановлен."))
                    : out;
        } catch (InterruptedException e) {
            stop.run();
            Thread.currentThread().interrupt();
            return new Out(-1, "");
        } finally {
            limit.cancel();
            cancel.remove(stop);
        }
    }

    /** The output of a command that has worked, or its errors and output together. */
    private static Out readBoth(Process p) throws InterruptedException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(), err = new ByteArrayOutputStream();
        Thread errors = background("git errors", () -> read(p.getErrorStream(), err));
        read(p.getInputStream(), out);
        int code = p.waitFor();
        errors.join(2000);
        String text = Shell.decode(out.toByteArray());
        return new Out(
                code, code == 0 ? text : (Shell.decode(err.toByteArray()) + "\n" + text).strip());
    }

    private static Thread background(String name, Runnable work) {
        Thread t = new Thread(work, name);
        t.setDaemon(true);
        t.start();
        return t;
    }

    private static void read(InputStream in, ByteArrayOutputStream to) {
        try (in) {
            byte[] b = new byte[16384];
            for (int n; (n = in.read(b)) > 0; ) {
                synchronized (to) {
                    if (to.size() < MAX_OUTPUT) to.write(b, 0, n);
                }
            }
        } catch (IOException ignored) {
            // the process was stopped
        }
    }
}
