// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.testing;

import static yuphy.engine.testing.Check.check;
import static yuphy.engine.testing.FakeProvider.args;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import yuphy.engine.skill.Skills;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** What several tests need: a folder of their own, archives with skills, a repository. */
public final class Fixtures {
    public static final Path TMP = folder();
    private static int skills;

    private Fixtures() {}

    private static Path folder() {
        try {
            return Files.createTempDirectory("agent-test");
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static final String PDF_SKILL =
            "---\n"
                    + "name: pdf-tools\n"
                    + "description: Extracts text from PDF_SKILL files. Use when the user mentions"
                    + " PDF.\n"
                    + "license: MIT\n"
                    + "metadata:\n"
                    + "  version: \"1.0\"\n"
                    + "---\n\n"
                    + "# PDF\n"
                    + "Run ${CLAUDE_SKILL_DIR}/scripts/run.sh, see [guide](references/guide.md)."
                    + " Request: $ARGUMENTS\n";

    // -------------------------------------------------------------- skills --

    public static Path zip(String name, Charset cs, Object... files) throws IOException {
        Path z = Files.createDirectories(TMP.resolve("zips")).resolve(name);
        try (ZipOutputStream out = new ZipOutputStream(Files.newOutputStream(z), cs)) {
            for (int i = 0; i < files.length; i += 2) {
                out.putNextEntry(new ZipEntry((String) files[i]));
                out.write(
                        files[i + 1] instanceof byte[] b
                                ? b
                                : ((String) files[i + 1]).getBytes(StandardCharsets.UTF_8));
                out.closeEntry();
            }
        }
        return z;
    }

    /** Installs a skill that is one SKILL.md. */
    public static void installSkill(Lab l, String md) throws IOException {
        Path z = zip("skill" + System.nanoTime() + ".zip", StandardCharsets.UTF_8, "SKILL.md", md);
        Skills.install(Skills.unpack(z, TMP.resolve("staging")).get(0), l.host.skillsDir());
    }

    public static JsonObject json(Object... kv) {
        return JsonParser.parseString(args(kv)).getAsJsonObject();
    }

    public static JsonArray array(String... s) {
        JsonArray a = new JsonArray();
        for (String x : s) a.add(x);
        return a;
    }

    public static int gitCode(Lab l, String... args) throws Exception {
        List<String> cmd =
                new ArrayList<>(
                        List.of(
                                "git",
                                "-c",
                                "user.name=Test",
                                "-c",
                                "user.email=t@example.org",
                                "-c",
                                "commit.gpgsign=false",
                                "-c",
                                "core.editor=true"));
        cmd.addAll(List.of(args));
        Process p =
                new ProcessBuilder(cmd)
                        .directory(l.base.toFile())
                        .redirectErrorStream(true)
                        .start();
        p.getInputStream().readAllBytes();
        return p.waitFor();
    }

    public static void git(Lab l, String... args) throws Exception {
        int code = gitCode(l, args);
        check(code == 0, "git " + String.join(" ", args) + ": " + code);
    }
}
