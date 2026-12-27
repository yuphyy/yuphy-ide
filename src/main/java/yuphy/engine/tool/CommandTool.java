// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import com.google.gson.JsonObject;

import yuphy.engine.api.Host;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.common.Texts;
import yuphy.engine.process.Shell;

import java.io.IOException;
import java.util.List;
import java.util.function.UnaryOperator;

/** Runs commands in the shell of the user. */
final class CommandTool implements Tool {
    /**
     * The shell of Windows may be PowerShell; a model that calls it by the other name is
     * understood.
     */
    static final List<String> NAMES = List.of("Bash", "PowerShell");

    private static final java.util.regex.Pattern GIT =
            java.util.regex.Pattern.compile(
                    "(?i)(?:^|[\\s;&|()'\"/\\\\])git(?:\\.exe)?(?=$|[\\s;&|()'\"])");
    private static final int DEFAULT_SECONDS = 120;
    private static final int MAX_SECONDS = 1200;
    private static final int MAX_SHOWN = 12_000;
    private static final int MAX_FOR_MODEL = 30_000;

    private final ToolContext context;
    private final Shell shell;
    private final UnaryOperator<String> maskProviderKey;

    CommandTool(ToolContext context, UnaryOperator<String> maskProviderKey) {
        this.context = context;
        this.maskProviderKey = maskProviderKey;
        this.shell = context.canRun() ? new Shell(context.host()) : null;
    }

    @Override
    public String name() {
        return shell == null ? NAMES.get(0) : shell.toolName();
    }

    @Override
    public boolean offered() {
        return shell != null;
    }

    /** "Git Bash", for the model. */
    String shellName() {
        return shell.describe();
    }

    @Override
    public JsonObject definition() {
        return ToolSchema.function(
                name(),
                "Runs a command in "
                        + shell.describe()
                        + " and returns its output and exit code. Every call starts in the project"
                        + " root. The command cannot ask for input. Do not start servers or"
                        + " watchers that never end. Use Read, Glob, Grep and Edit instead of cat,"
                        + " find, grep and sed.",
                ToolSchema.properties(
                        "command",
                        ToolSchema.property("string", "Command to run"),
                        "timeout",
                        ToolSchema.property(
                                "integer", "Time limit in seconds, 120 by default, at most 1200"),
                        "description",
                        ToolSchema.property(
                                "string",
                                "What the command does, in a few words, in the user's language")),
                "command");
    }

    @Override
    public CallView view(ToolArguments a) {
        return new CallView(Lang.t("Command", "Команда"), Texts.orEmpty(a.text("command")), name());
    }

    @Override
    public Effect effect() {
        return Effect.COMMAND;
    }

    @Override
    public String preparing() {
        return Lang.t("Preparing a command…", "Готовит команду…");
    }

    @Override
    public String working() {
        return Lang.t("Running a command…", "Выполняет команду…");
    }

    @Override
    public ToolResult run(ToolArguments a) throws IOException {
        if (!context.canRun())
            throw new ToolError("Running commands is turned off in the settings.");
        String command = a.required("command");
        int seconds = seconds(a);
        Host host = context.host();
        if (!host.gitEnabled(context.project()) && GIT.matcher(command).find())
            throw new ToolError(
                    Lang.t(
                            "Git is off. Work with files or ask the user to enable Git in Commit.",
                            "Git выключен. Работайте с файлами или предложите включить Git в"
                                    + " разделе «Коммит»."));
        context.ranCommands(true);
        host.commandOutput(
                context.project(), "$ " + maskProviderKey.apply(Secrecy.mask(command)) + "\n");
        Secrecy.Masker stream = new Secrecy.Masker();
        Shell.Output o =
                shell.run(
                        command,
                        context.paths().base(),
                        context.scratch(),
                        seconds,
                        context.cancel(),
                        s -> host.commandOutput(context.project(), s),
                        text -> maskProviderKey.apply(stream.mask(text)));
        String out = o.text().stripTrailing(), shown = Texts.cutMiddle(out, MAX_SHOWN);
        String forModel =
                Texts.cutMiddle(out, Math.min(context.maxOutput(), MAX_FOR_MODEL))
                        + (out.isEmpty() ? "" : "\n");
        if (o.code() == Shell.STOPPED) {
            return new ToolResult(
                    forModel + "(stopped: the command did not finish in " + seconds + " s)",
                    true,
                    Lang.t("stopped after ", "остановлена через ") + seconds + Lang.t(" s", " с"),
                    shown,
                    null,
                    null,
                    true);
        }
        return new ToolResult(
                forModel + "(exit code " + o.code() + ")",
                o.code() != 0,
                o.code() == 0 ? took(o.millis()) : Lang.t("code ", "код ") + o.code(),
                shown,
                null,
                o.code(),
                false);
    }

    private static int seconds(ToolArguments a) {
        int t = a.number(DEFAULT_SECONDS, "timeout");
        if (t > 5000) t /= 1000; // some models count in milliseconds
        return Math.max(1, Math.min(MAX_SECONDS, t));
    }

    /** Nothing for a quick one. */
    static String took(long millis) {
        return millis < 1000 ? "" : Texts.duration(millis);
    }
}
