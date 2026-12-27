// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.process;

import yuphy.engine.common.Cancel;
import yuphy.engine.common.Platform;
import yuphy.engine.common.Product;
import yuphy.engine.file.TextFile;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * Runs the agent's terminal commands: bash (Git Bash on Windows) or PowerShell when there is no
 * bash.
 */
public final class Shell {
    private static final int KEEP_BYTES = 4 * 1024 * 1024;

    /** Longer commands do not fit into the command line of Windows. */
    private static final int MAX_ENCODED = 10_000;

    /** The code of a command that was stopped because of the time. */
    public static final int STOPPED = -1;

    /**
     * @param code exit code; -1 when the command was stopped by the timeout
     */
    public record Output(int code, String text, long millis) {}

    private final ProcessLauncher launcher;
    private final String bash;
    private final boolean userTerminal;

    public Shell(ProcessLauncher launcher) {
        this(launcher, false);
    }

    /** Only commands entered directly into the terminal inherit the user's full environment. */
    public static Shell forUserTerminal(ProcessLauncher launcher) {
        return new Shell(launcher, true);
    }

    private Shell(ProcessLauncher launcher, boolean userTerminal) {
        this.launcher = launcher;
        this.userTerminal = userTerminal;
        this.bash =
                Platform.WINDOWS
                        ? gitBash(System.getenv())
                        : Files.isExecutable(Path.of("/bin/bash")) ? "/bin/bash" : "/bin/sh";
    }

    /** Name of the tool: the model writes the syntax this name suggests. */
    public String toolName() {
        return bash != null ? "Bash" : "PowerShell";
    }

    public String describe() {
        if (bash == null) return "Windows PowerShell";
        return Platform.WINDOWS ? "Git Bash on Windows (use forward slashes in paths)" : bash;
    }

    /** bash.exe of Git for Windows; the one in System32 belongs to WSL and sees other files. */
    public static String gitBash(Map<String, String> env) {
        List<String> dirs = new ArrayList<>();
        for (Map.Entry<String, String> e : env.entrySet()) {
            String k = e.getKey().toUpperCase(Locale.ROOT);
            if (k.equals("PROGRAMFILES")
                    || k.equals("PROGRAMFILES(X86)")
                    || k.equals("PROGRAMW6432")) dirs.add(e.getValue() + "\\Git");
            if (k.equals("LOCALAPPDATA")) dirs.add(e.getValue() + "\\Programs\\Git");
            if (k.equals("PATH")) {
                for (String p : e.getValue().split(File.pathSeparator)) {
                    File git = new File(p.trim().replace("\"", ""), "git.exe"); // …\Git\cmd\git.exe
                    if (git.isFile() && git.getParentFile().getParentFile() != null) {
                        dirs.add(git.getParentFile().getParent());
                        if (git.getParentFile().getParentFile().getParentFile() != null) {
                            dirs.add(
                                    git.getParentFile()
                                            .getParentFile()
                                            .getParent()); // …\Git\mingw64\bin\git.exe
                        }
                    }
                }
            }
        }
        for (String d : dirs) {
            File f = new File(d, "bin\\bash.exe");
            if (f.isFile()) return f.getPath();
        }
        return null;
    }

    /**
     * Runs a command in {@code workDir}. The text of the command goes through a file (or an encoded
     * argument), so quotes and line breaks in it survive on every system.
     */
    public Output run(String command, Path workDir, Path scratch, int timeoutSec, Cancel cancel)
            throws IOException {
        return run(command, workDir, scratch, timeoutSec, cancel, null);
    }

    /**
     * @param live gets the finished lines of the output at once, or null
     */
    public Output run(
            String command,
            Path workDir,
            Path scratch,
            int timeoutSec,
            Cancel cancel,
            Consumer<String> live)
            throws IOException {
        cancel.check();
        Files.createDirectories(scratch);
        Script script = bash != null ? forBash(command, scratch) : forPowerShell(command, scratch);
        try {
            return run(script.call, workDir, timeoutSec, cancel, live);
        } finally {
            script.delete();
        }
    }

    /**
     * A way to start a command.
     *
     * @param file with the text of the command, or null when the call holds it
     */
    private record Script(List<String> call, Path file) {
        void delete() {
            try {
                if (file != null) Files.deleteIfExists(file);
            } catch (IOException e) {
                // still open in a background process
            }
        }
    }

    private Script forBash(String command, Path scratch) throws IOException {
        Path file = Files.createTempFile(scratch, "cmd", ".sh");
        Files.writeString(file, command.replace("\r\n", "\n") + "\n", StandardCharsets.UTF_8);
        return new Script(List.of(bash, file.toString().replace('\\', '/')), file);
    }

    private static Script forPowerShell(String command, Path scratch) throws IOException {
        String text =
                "$ProgressPreference='SilentlyContinue'\n"
                        + "[Console]::OutputEncoding=[System.Text.Encoding]::UTF8\n"
                        + "$OutputEncoding=[System.Text.Encoding]::UTF8\n"
                        + command
                        + "\nif ($null -ne $LASTEXITCODE) { exit $LASTEXITCODE }\n";
        List<String> call =
                new ArrayList<>(List.of("powershell.exe", "-NoProfile", "-NonInteractive"));
        if (text.length() <= MAX_ENCODED) {
            byte[] bytes = text.getBytes(StandardCharsets.UTF_16LE);
            call.addAll(List.of("-EncodedCommand", Base64.getEncoder().encodeToString(bytes)));
            return new Script(call, null);
        }
        Path file = Files.createTempFile(scratch, "cmd", ".ps1");
        Files.writeString(file, "\uFEFF" + text, StandardCharsets.UTF_8);
        call.addAll(List.of("-ExecutionPolicy", "Bypass", "-File", file.toString()));
        return new Script(call, file);
    }

    private Output run(
            List<String> call, Path workDir, int timeoutSec, Cancel cancel, Consumer<String> live)
            throws IOException {
        long started = System.currentTimeMillis();
        Process p;
        if (userTerminal) {
            p = launcher.start(call, workDir);
        } else {
            Map<String, String> environment =
                    CommandEnvironment.select(launcher.environment(), Platform.WINDOWS);
            cancel.check();
            p = launcher.startWithEnvironment(call, environment, workDir);
        }
        Runnable kill = () -> kill(p);
        cancel.onCancel(kill);
        try {
            p.getOutputStream().close(); // a command that asks for input gets the end of file
            Tail tail = new Tail(live);
            Thread reader =
                    new Thread(
                            () -> tail.readFrom(p.getInputStream()),
                            Product.ID + " command output");
            reader.setDaemon(true);
            reader.start();
            boolean done = p.waitFor(timeoutSec, TimeUnit.SECONDS);
            if (!done) kill(p);
            // a process left in the background may keep the output open: do not wait for it forever
            reader.join(done ? 2000 : 1000);
            cancel.check();
            return new Output(
                    done ? p.exitValue() : STOPPED,
                    tail.text(),
                    System.currentTimeMillis() - started);
        } catch (InterruptedException e) {
            kill(p);
            Thread.currentThread().interrupt();
            throw new Cancel.Cancelled();
        } finally {
            cancel.remove(kill);
        }
    }

    public static void kill(Process p) {
        try {
            p.toHandle().descendants().forEach(ProcessHandle::destroyForcibly);
        } catch (RuntimeException ignored) {
            // the system does not tell about them: at least the program itself is stopped
        }
        p.destroyForcibly();
    }

    /** The beginning and the end of a long output. */
    private static final class Tail {
        private final ByteArrayOutputStream head = new ByteArrayOutputStream();
        private byte[] tail = new byte[0];
        private boolean cut;
        private final Consumer<String> live;
        private final ByteArrayOutputStream line = new ByteArrayOutputStream();

        Tail(Consumer<String> live) {
            this.live = live;
        }

        /** Passes on whole lines, so that a letter is never cut in the middle. */
        private void show(byte[] b, int n, boolean last) {
            if (live == null) return;
            line.write(b, 0, n);
            byte[] all = line.toByteArray();
            int end = all.length;
            while (!last && end > 0 && all[end - 1] != '\n') end--;
            if (!last && end == 0 && all.length < 64 * 1024) return;
            if (end == 0) end = all.length;
            line.reset();
            line.write(all, end, all.length - end);
            if (end > 0) live.accept(decode(Arrays.copyOf(all, end)));
        }

        void readFrom(InputStream in) {
            byte[] buf = new byte[16 * 1024];
            try (in) {
                int n;
                while ((n = in.read(buf)) >= 0) {
                    add(buf, n);
                    show(buf, n, false);
                }
                show(buf, 0, true);
            } catch (IOException ignored) {
                // the process was stopped
            }
        }

        private synchronized void add(byte[] b, int n) {
            int toHead = Math.min(n, KEEP_BYTES - head.size());
            if (toHead > 0) head.write(b, 0, toHead);
            int rest = n - Math.max(0, toHead);
            if (rest <= 0) return;
            byte[] joined = new byte[tail.length + rest];
            System.arraycopy(tail, 0, joined, 0, tail.length);
            System.arraycopy(b, n - rest, joined, tail.length, rest);
            if (joined.length > 2 * 256 * 1024) {
                joined = Arrays.copyOfRange(joined, joined.length - 256 * 1024, joined.length);
                cut = true;
            }
            tail = joined;
        }

        synchronized String text() {
            String s = decode(head.toByteArray());
            if (tail.length > 0) s += (cut ? "\n[…]\n" : "") + decode(tail);
            return s;
        }
    }

    /**
     * Console programs on Windows may write in the system code page: lines that are not UTF-8 are
     * read in it.
     */
    public static String decode(byte[] b) {
        String s = TextFile.strict(b, StandardCharsets.UTF_8);
        if (s == null) {
            Charset sys = StandardCharsets.UTF_8;
            try {
                sys = Charset.forName(System.getProperty("native.encoding", "UTF-8"));
            } catch (RuntimeException ignored) {
                // an encoding Java does not know: UTF-8 stays
            }
            StringBuilder sb = new StringBuilder();
            int from = 0;
            for (int i = 0; i <= b.length; i++) {
                if (i < b.length && b[i] != '\n') continue;
                byte[] line = Arrays.copyOfRange(b, from, Math.min(i + 1, b.length));
                String l = TextFile.strict(line, StandardCharsets.UTF_8);
                sb.append(l != null ? l : new String(line, sys));
                from = i + 1;
            }
            s = sb.toString();
        }
        // colors and cursor movements, progress bars redrawn with \r
        s =
                s.replaceAll("\u001B\\[[0-9;?]*[ -/]*[@-~]", "")
                        .replaceAll("\u001B\\][^\u0007\u001B]*(\u0007|\u001B\\\\)", "");
        return s.replace("\r\n", "\n").replaceAll("(?md)^[^\n]*\r(?!$)", "").replace("\r", "");
    }
}
