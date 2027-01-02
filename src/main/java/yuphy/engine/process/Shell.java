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
import java.util.function.UnaryOperator;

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

    private TerminalText last;
    private boolean complete;

    /** A background writer or a broken pipe can leave even a successful command incomplete. */
    public boolean outputComplete() {
        return complete;
    }

    public TerminalText lastOutput() {
        return last;
    }

    private final ProcessLauncher launcher;
    private final String bash;
    private final boolean userTerminal;
    private final Charset encoding;

    public Shell(ProcessLauncher launcher) {
        this(launcher, false, null);
    }

    /** Only commands entered directly into the terminal inherit the user's full environment. */
    public static Shell forUserTerminal(ProcessLauncher launcher) {
        return forUserTerminal(launcher, null);
    }

    /** An explicit encoding is local to this terminal command, never an agent or the JVM. */
    public static Shell forUserTerminal(ProcessLauncher launcher, Charset encoding) {
        return new Shell(launcher, true, encoding);
    }

    private Shell(ProcessLauncher launcher, boolean userTerminal, Charset encoding) {
        this.encoding = encoding;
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
        return run(command, workDir, scratch, timeoutSec, cancel, live, null);
    }

    /** Filters complete lines before they reach the live console or the bounded output buffer. */
    public Output run(
            String command,
            Path workDir,
            Path scratch,
            int timeoutSec,
            Cancel cancel,
            Consumer<String> live,
            UnaryOperator<String> filter)
            throws IOException {
        cancel.check();
        Files.createDirectories(scratch);
        Script script = bash != null ? forBash(command, scratch) : forPowerShell(command, scratch);
        try {
            var tail = new Tail(live, filter, encoding, userTerminal && Platform.WINDOWS);
            last = null;
            complete = false;
            Output result = run(script.call, workDir, timeoutSec, cancel, tail);
            complete = tail.eof;
            if (userTerminal && filter == null) last = tail.snapshot();
            return result;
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

    private Output run(List<String> call, Path workDir, int timeoutSec, Cancel cancel, Tail tail)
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
        private final UnaryOperator<String> filter;
        private final ByteArrayOutputStream line = new ByteArrayOutputStream();
        private boolean skippingLine;
        private volatile boolean eof;

        private final Charset encoding;
        private final boolean windowsTerminal;

        Tail(
                Consumer<String> live,
                UnaryOperator<String> filter,
                Charset encoding,
                boolean windowsTerminal) {
            this.encoding = encoding;
            this.windowsTerminal = windowsTerminal;
            this.live = live;
            this.filter = filter;
        }

        /** Passes on whole lines, so that a letter is never cut in the middle. */
        private void show(byte[] b, int n, boolean last) {
            if (live == null && filter == null) return;
            int from = skipOversizedLine(b, n);
            int end = n;
            while (!last && end > from && b[end - 1] != '\n') end--;
            if (filter == null && end == 0 && line.size() + n >= 64 * 1024) end = n;
            if (last || end > from) {
                line.write(b, from, end - from);
                if (line.size() > 0) emit(decode(line.toByteArray(), encoding, windowsTerminal));
                line.reset();
            }
            line.write(b, end, n - end);
        }

        /** A split secret cannot be recognized on either side of a forced cut. */
        private int skipOversizedLine(byte[] b, int n) {
            if (!skippingLine && line.size() + n <= KEEP_BYTES) return 0;
            int end = 0;
            while (end < n && b[end] != '\n') end++;
            if (!skippingLine) {
                if (line.size() + end <= KEEP_BYTES) return 0;
                line.reset();
                emit("[…]\n");
            }
            skippingLine = end == n;
            return skippingLine ? n : end + 1;
        }

        private void emit(String text) {
            if (filter != null) {
                text = filter.apply(text);
                byte[] safe = text.getBytes(StandardCharsets.UTF_8);
                add(safe, safe.length);
            }
            if (live != null) live.accept(text);
        }

        void readFrom(InputStream in) {
            byte[] buf = new byte[16 * 1024];
            try (in) {
                int n;
                while ((n = in.read(buf)) >= 0) {
                    if (filter == null) add(buf, n);
                    show(buf, n, false);
                }
                show(buf, 0, true);
                eof = true;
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

        synchronized TerminalText snapshot() {
            return head.size() == 0 || tail.length != 0 || cut
                    ? null
                    : new TerminalText(head.toByteArray());
        }

        synchronized String text() {
            Charset output = filter == null ? encoding : StandardCharsets.UTF_8;
            String s = decode(head.toByteArray(), output, windowsTerminal);
            if (tail.length > 0)
                s += (cut ? "\n[…]\n" : "") + decode(tail, output, windowsTerminal);
            return s;
        }
    }

    /**
     * Console programs on Windows may write in the system code page: lines that are not UTF-8 are
     * read in it.
     */
    public static String decode(byte[] b) {
        return decode(b, null, false);
    }

    static Charset nativeCharset() {
        try {
            return Charset.forName(System.getProperty("native.encoding", "UTF-8"));
        } catch (RuntimeException ignored) {
            // Use UTF-8 when the platform encoding is unavailable.
            return StandardCharsets.UTF_8;
        }
    }

    static String decode(byte[] b, Charset encoding, boolean windowsTerminal) {
        if (windowsTerminal) return TerminalText.read(b, encoding, nativeCharset()).text();
        String s =
                encoding == null
                        ? TextFile.strict(b, StandardCharsets.UTF_8)
                        : new String(b, encoding);
        if (s == null) {
            Charset sys = nativeCharset();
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
        return clean(s);
    }

    static String clean(String s) {
        // colors and cursor movements, progress bars redrawn with \r
        s =
                s.replaceAll("\u001B\\[[0-9;?]*[ -/]*[@-~]", "")
                        .replaceAll("\u001B\\][^\u0007\u001B]*(\u0007|\u001B\\\\)", "");
        return s.replace("\r\n", "\n").replaceAll("(?md)^[^\n]*\r(?!$)", "").replace("\r", "");
    }
}
