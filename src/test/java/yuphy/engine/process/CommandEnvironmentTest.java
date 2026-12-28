// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.process;

import static yuphy.engine.testing.Check.*;
import static yuphy.engine.testing.FakeProvider.*;
import static yuphy.engine.testing.TestRun.test;

import yuphy.engine.common.Cancel;
import yuphy.engine.testing.Lab;

import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class CommandEnvironmentTest {
    private CommandEnvironmentTest() {}

    public static void run() {
        test(
                "terminal: UTF-8, Windows OEM 866 and explicit decoding are isolated from agent"
                        + " output",
                () -> {
                    String before = System.getProperty("native.encoding");
                    try {
                        System.setProperty("native.encoding", "windows-1251");
                        var bytes = new java.io.ByteArrayOutputStream();
                        byte[] utf = "Проверка\n".getBytes(StandardCharsets.UTF_8);
                        Charset oem = Charset.forName("IBM866");
                        for (String original :
                                List.of(
                                        "Проверка",
                                        "Задача 1",
                                        "Готово",
                                        "Проект Java/Main.java",
                                        "Страница: 866")) {
                            for (Charset encoding :
                                    List.of(
                                            oem,
                                            Charset.forName("windows-1251"),
                                            StandardCharsets.UTF_8)) {
                                same(
                                        Shell.decode(original.getBytes(encoding), null, true),
                                        original);
                            }
                        }
                        byte[] cmd = "Проверка\r\n".getBytes(oem);
                        bytes.writeBytes(utf);
                        bytes.writeBytes(cmd);
                        same(Shell.decode(bytes.toByteArray(), null, true), "Проверка\nПроверка\n");
                        same(Shell.decode(cmd, oem, true), "Проверка\n");
                        same(Shell.decode(utf, StandardCharsets.UTF_8, true), "Проверка\n");
                        same(
                                Shell.decode(cmd),
                                new String(cmd, Charset.forName("windows-1251")).replace("\r", ""));
                    } finally {
                        if (before == null) System.clearProperty("native.encoding");
                        else System.setProperty("native.encoding", before);
                    }
                });
        test(
                "terminal auto mode respects line boundaries, ambiguity, box drawings and explicit"
                        + " overrides",
                () -> {
                    Charset ansi = Charset.forName("windows-1251"), oem = Charset.forName("IBM866");
                    var bytes = new java.io.ByteArrayOutputStream();
                    bytes.writeBytes("Hello\nЖурнал\n".getBytes(StandardCharsets.UTF_8));
                    bytes.writeBytes("Проект Java\n".getBytes(ansi));
                    bytes.writeBytes("┌──┐\nЗадача 2".getBytes(oem));
                    var mixed = TerminalText.read(bytes.toByteArray(), null, ansi);
                    same(mixed.text(), "Hello\nЖурнал\nПроект Java\n┌──┐\nЗадача 2");
                    same(mixed.encoding(), "mixed");
                    var ambiguous = TerminalText.read(new byte[] {(byte) 0xe1}, null, ansi);
                    same(ambiguous.uncertain(), true);
                    same(ambiguous.encoding(), oem.name());
                    same(TerminalText.read(new byte[] {(byte) 0xe1}, ansi, ansi).text(), "б");
                    same(
                            TerminalText.read(
                                            new byte[] {(byte) 0xd0}, null, StandardCharsets.UTF_8)
                                    .text(),
                            "�");
                });
        test(
                "commands: exact variable names keep paths and locale, dropping private values",
                () -> {
                    Map<String, String> paths =
                            Map.of(
                                    "PATH",
                                    "/opt/tools with spaces:/bin",
                                    "HOME",
                                    "/home/тест",
                                    "LC_ALL",
                                    "C.UTF-8",
                                    "JAVA_HOME",
                                    "/opt/java",
                                    "GIT_CONFIG_GLOBAL",
                                    "/home/тест/git config");
                    var parent = new HashMap<>(paths);
                    for (String name :
                            List.of(
                                    "OPENAI_API_KEY",
                                    "GH_TOKEN",
                                    "AWS_SESSION_TOKEN",
                                    "SSH_AUTH_SOCK",
                                    "DBUS_SESSION_BUS_ADDRESS",
                                    "MY_SETTING",
                                    "GIT_CONFIG_VALUE_0",
                                    "GIT_ASKPASS",
                                    "GRADLE_OPTS",
                                    "JAVA_TOOL_OPTIONS",
                                    "BASH_ENV",
                                    "ENV",
                                    "LC_PRIVATE",
                                    "HTTP_PROXY",
                                    "Path")) parent.put(name, "opaque");
                    parent.put("LANGUAGE", "sk-" + "a".repeat(30));
                    check(CommandEnvironment.select(parent, false).equals(paths), "variable set");
                    check(parent.containsKey("MY_SETTING"), "parent environment changed");
                });
        test(
                "commands: Windows keeps original casing and Git Bash paths",
                () -> {
                    Map<String, String> paths =
                            Map.of(
                                    "Path",
                                    "C:\\Program Files\\Git\\cmd;C:\\Windows",
                                    "Pathext",
                                    ".CMD;.EXE",
                                    "SystemRoot",
                                    "C:\\Windows",
                                    "ProgramFiles(x86)",
                                    "C:\\Program Files (x86)",
                                    "LocalAppData",
                                    "C:\\Users\\тест\\AppData\\Local",
                                    "comSPEC",
                                    "C:\\Windows\\System32\\cmd.exe");
                    var parent = new HashMap<>(paths);
                    parent.put("Api_Key", "synthetic");
                    parent.put("ProgramFiles_Private", "synthetic");
                    check(CommandEnvironment.select(parent, true).equals(paths), "Windows paths");
                });
        test(
                "commands: the agent and direct terminal have separate environments",
                () -> {
                    try (Lab lab = new Lab()) {
                        lab.access("full");
                        lab.host.extraEnvironment.put("SHELL_TEST_PRIVATE", "synthetic");
                        lab.api.then(
                                calls(
                                        "Bash",
                                        args(
                                                "command",
                                                "test -z \"$SHELL_TEST_PRIVATE\" && echo filtered"
                                                        + " >&2")),
                                text("Done."));
                        lab.ask("Check");
                        has(lab.api.sent(1), "filtered");
                        has(lab.api.sent(1), "(exit code 0)");
                        var manual =
                                Shell.forUserTerminal(lab.host)
                                        .run(
                                                "test -n \"$SHELL_TEST_PRIVATE\"",
                                                lab.base,
                                                lab.chat(),
                                                10,
                                                new Cancel());
                        same(manual.code(), 0);
                    }
                });
    }
}
