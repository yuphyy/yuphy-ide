// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import com.google.gson.JsonObject;

import yuphy.engine.common.Lang;
import yuphy.engine.process.ProgramFinder;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/** A local server: one line, one message. */
final class LocalChannel extends DuplexChannel {
    private final McpContext context;
    private final Process process;
    private final OutputStream out;
    private final StringBuilder log = new StringBuilder();
    private volatile boolean stopping;

    LocalChannel(McpContext context, Listener listener) throws IOException {
        super(listener);
        this.context = context;
        process = launch();
        out = process.getOutputStream();
        context.start("in", this::readMessages);
        context.start("log", this::readLog);
    }

    private Process launch() throws IOException {
        Map<String, String> own = new LinkedHashMap<>();
        context.server().env().forEach((k, v) -> own.put(k, context.expand(v)));
        Map<String, String> all = new LinkedHashMap<>(context.host().environment());
        all.putAll(own);
        Path dir = workDir();
        List<String> command =
                new ArrayList<>(context.server().command().stream().map(context::expand).toList());
        String program = ProgramFinder.find(command.get(0), all, dir);
        if (program == null) throw missing(command.get(0));
        command.set(0, program);
        context.verify();
        var target =
                new yuphy.engine.api.ProjectInfo(context.project().key(), "MCP", dir.toRealPath());
        if (context.host().taskWorkspace(target))
            throw new McpException(yuphy.engine.api.CapabilityPolicy.TASK.reason());
        return context.host().startSeparate(command, own, dir);
    }

    private Path workDir() throws McpException {
        String cwd = context.server().cwd();
        try {
            Path dir = cwd == null ? context.base() : context.base().resolve(context.expand(cwd));
            if (!Files.isDirectory(dir))
                throw new McpException(Lang.t("there is no folder ", "нет папки ") + dir);
            return dir;
        } catch (InvalidPathException e) {
            throw new McpException(Lang.t("wrong cwd folder: ", "неверная папка cwd: ") + cwd);
        }
    }

    private static McpException missing(String program) {
        String advice =
                switch (program) {
                    case "npx", "node" -> Lang.t(": install Node.js", ": установите Node.js");
                    case "uvx", "uv" -> Lang.t(": install uv", ": установите uv");
                    default -> "";
                };
        return new McpException(
                Lang.t("the program “", "программа «")
                        + program
                        + Lang.t("” was not found", "» не найдена")
                        + advice
                        + Lang.t(". You can give its full path.", ". Можно указать полный путь."));
    }

    private void readMessages() {
        try (BufferedReader r = reader(process.getInputStream())) {
            for (String l; (l = r.readLine()) != null; ) if (!l.isBlank()) receive(l);
        } catch (IOException ignored) {
            // the process was stopped
        }
        ended();
    }

    private void readLog() {
        try (BufferedReader r = reader(process.getErrorStream())) {
            for (String l; (l = r.readLine()) != null; ) {
                synchronized (log) {
                    log.append(l.length() > 1000 ? l.substring(0, 1000) : l).append('\n');
                    if (log.length() > 8000) log.delete(0, log.length() - 4000);
                }
            }
        } catch (IOException ignored) {
            // the process was stopped
        }
    }

    private static BufferedReader reader(InputStream in) {
        return new BufferedReader(new InputStreamReader(in, StandardCharsets.UTF_8));
    }

    private void ended() {
        String code = "";
        try {
            if (process.waitFor(2, TimeUnit.SECONDS))
                code = Lang.t(" (code ", " (код ") + process.exitValue() + ")";
            Thread.sleep(50); // the last lines of the log
        } catch (InterruptedException ignored) {
            // then the message has no exit code
        }
        fail(
                new McpException(
                        Lang.t("the server has ended", "сервер завершился") + code + logTail()));
    }

    /** The end of what the server has written to its log. */
    @Override
    String logTail() {
        synchronized (log) {
            String s = log.toString().replaceAll("\u001B\\[[0-9;]*[A-Za-z]", "").strip();
            return s.isEmpty()
                    ? ""
                    : ": " + (s.length() > 600 ? "…" + s.substring(s.length() - 600) : s);
        }
    }

    @Override
    void tell(JsonObject message) throws IOException {
        byte[] b = (message + "\n").getBytes(StandardCharsets.UTF_8);
        synchronized (out) {
            out.write(b);
            out.flush();
        }
    }

    @Override
    boolean alive() {
        return super.alive() && process.isAlive();
    }

    /** Closes the input, as the protocol asks, and ends the process when it stays. */
    @Override
    void close() {
        if (stopping) return;
        stopping = true;
        List<ProcessHandle> all = new ArrayList<>(process.descendants().toList());
        try {
            out.close();
        } catch (IOException ignored) {
            // the server has closed it itself
        }
        context.start(
                "stop",
                () -> {
                    try {
                        process.waitFor(2, TimeUnit.SECONDS);
                    } catch (InterruptedException ignored) {
                        // it is stopped below without waiting
                    }
                    all.addAll(process.descendants().toList());
                    process.destroyForcibly();
                    for (ProcessHandle h : all) h.destroyForcibly();
                });
    }
}
