// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.skill;

import yuphy.engine.common.Lang;
import yuphy.engine.common.Secrecy;
import yuphy.engine.llm.LlmException;
import yuphy.engine.llm.ProviderProfile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;

/**
 * Text-only use of an installed skill. No directory listing, script or tool declaration on the
 * wire.
 */
public final class AnalysisSkill {
    public record Ref(String origin, String project, String role, String name, String version) {}

    private record Local(Skill skill, String version) {}

    private static final int MAX_BYTES = 64 * 1024;
    private static final Pattern PATH =
            Pattern.compile(
                    "(?i)(?:[a-z]:[/\\\\]|(?:^|[\\s(=\"'$:])(?:/|\\\\\\\\|~[/\\\\]|\\.\\.?[/\\\\])|\\$\\{|\\$ARGUMENTS|\\b(?:scripts?|resources?|references?|assets?)[/\\\\])",
                    Pattern.MULTILINE);
    private static final Pattern COMMAND =
            Pattern.compile(
                    "(?i)\\b(?:run|launch|execute|invoke|start|bash|shell|powershell|cmd|python[23]?|node|mcp|ocr|curl|wget|subprocess|scripts?)\\b|\\.(?:sh|ps1|bat|cmd|py|js)\\b|```|~~~");
    private final Ref ref;
    private final String text;
    private final Path root;
    private final Set<String> disabled;

    private AnalysisSkill(Ref ref, String text, Path root, Set<String> disabled) {
        this.ref = ref;
        this.text = text;
        this.root = root;
        this.disabled = Set.copyOf(disabled);
    }

    public Ref ref() {
        return ref;
    }

    public String text() {
        return text;
    }

    public static List<String> names(Path root, Set<String> disabled) {
        return installed(root, disabled).stream()
                .map(s -> s.skill.name())
                .distinct()
                .sorted()
                .toList();
    }

    private static List<Local> installed(Path root, Set<String> disabled) {
        List<Local> list = new ArrayList<>();
        if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return list;
        try (var dirs = Files.list(root)) {
            for (var dir : dirs.sorted().toList()) {
                String id = dir.getFileName().toString();
                if (id.startsWith(".") || disabled.contains(id)) continue;
                try {
                    var value = read(root, dir);
                    var metadata = Skills.describe(dir, id, value, 1);
                    if (!disabled.contains(metadata.name()) && !Secrecy.hasSecret(metadata.name()))
                        list.add(new Local(metadata, ProviderProfile.revision(value)));
                } catch (IOException | RuntimeException unavailable) {
                    // A malformed or unreadable skill cannot be selected.
                }
            }
        } catch (IOException unavailable) {
            // No automatic selection. An explicit request will fail closed.
            return List.of();
        }
        return list;
    }

    private static String read(Path root, Path dir) throws IOException {
        Path file = dir.resolve(Skills.FILE);
        if (!Files.isDirectory(dir, LinkOption.NOFOLLOW_LINKS)
                || !Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS)
                || !root.toRealPath()
                        .resolve(dir.getFileName())
                        .resolve(Skills.FILE)
                        .equals(file.toRealPath())) throw new IOException();
        try (var in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            byte[] bytes = in.readNBytes(MAX_BYTES + 1);
            if (bytes.length > MAX_BYTES) throw new IOException();
            return StandardCharsets.UTF_8
                    .newDecoder()
                    .decode(java.nio.ByteBuffer.wrap(bytes))
                    .toString();
        }
    }

    private static Ref reference(Path root, String project, Local local) {
        return new Ref(
                ProviderProfile.revision(
                        root.toAbsolutePath().normalize() + "/" + local.skill.dir().getFileName()),
                project,
                "analysis",
                local.skill.name(),
                local.version);
    }

    public boolean current() {
        var found =
                installed(root, disabled).stream()
                        .filter(s -> s.skill.name().equals(ref.name))
                        .toList();
        return found.size() == 1 && reference(root, ref.project, found.getFirst()).equals(ref);
    }

    public static AnalysisSkill choose(
            Path root,
            Set<String> disabled,
            String project,
            String manual,
            boolean auto,
            String question,
            List<String> files,
            Ref profile)
            throws LlmException {
        if (manual.isBlank() && profile == null && !auto) return null;
        var list = installed(root, disabled);
        if (profile != null
                && list.stream().noneMatch(s -> reference(root, project, s).equals(profile)))
            throw unavailable();
        String id =
                !manual.isBlank()
                        ? manual
                        : profile != null ? profile.name : automatic(list, question, files);
        if (id.isEmpty()) return null;
        var found = list.stream().filter(s -> s.skill.name().equals(id)).toList();
        if (found.size() != 1) throw unavailable();
        var local = found.getFirst();
        var ref = reference(root, project, local);
        if (profile != null && profile.name.equals(id) && !ref.equals(profile)) throw unavailable();
        String value;
        try {
            value = read(root, local.skill.dir());
        } catch (IOException changed) {
            throw unavailable();
        }
        if (!ProviderProfile.revision(value).equals(ref.version)) throw unavailable();
        String instruction =
                Skills.body(
                                value.replaceFirst("^\\uFEFF", "")
                                        .replace("\r\n", "\n")
                                        .replace('\r', '\n'))
                        .strip();
        String lower = instruction.toLowerCase(Locale.ROOT);
        if (instruction.isBlank()
                || PATH.matcher(instruction).find()
                || COMMAND.matcher(instruction).find()
                || Lang.contains(Lang.both("script", "скрипт"), lower)
                || Lang.contains(Lang.both("execute ", "выполни"), lower)
                || Lang.contains(Lang.both("run ", "запуст"), lower)
                || !Secrecy.mask(instruction).equals(instruction))
            throw new LlmException(
                    LlmException.Kind.CONFIG,
                    Lang.t(
                            "This method needs an unavailable step or contains a path or private"
                                    + " data. Choose a text-only skill or continue without it.",
                            "Методика требует недоступного шага или содержит путь или закрытые"
                                + " данные. Выберите текстовый навык или продолжите без него."));
        return new AnalysisSkill(ref, instruction, root, disabled);
    }

    private static String automatic(List<Local> choices, String question, List<String> files)
            throws LlmException {
        Set<String> matches = new LinkedHashSet<>();
        String q = question.toLowerCase(Locale.ROOT);
        for (var local : choices) {
            Skill skill = local.skill;
            var matcher = new AutoSkills(List.of(skill));
            var description = skill.description().toLowerCase(Locale.ROOT);
            boolean specific = q.matches("(?s).*\\b\\d+(?:\\.\\d+)+\\b.*");
            if (!matcher.forText(question).isEmpty()
                    || files.stream().anyMatch(n -> matcher.forFile(n) != null)
                    || q.contains(skill.name().toLowerCase(Locale.ROOT))
                    || specific
                            && (skill.name().equals("find-evidence")
                                    || Lang.contains(
                                            Lang.both("specific section", "конкретном пункт"),
                                            description))) matches.add(skill.name());
        }
        if (matches.size() > 1)
            throw new LlmException(
                    LlmException.Kind.CONFIG,
                    Lang.t(
                            "Several skills match. Choose one or continue without a skill.",
                            "Подходят несколько навыков. Выберите один или продолжите без"
                                    + " навыка."));
        return matches.isEmpty() ? "" : matches.iterator().next();
    }

    private static LlmException unavailable() {
        return new LlmException(
                LlmException.Kind.CONFIG,
                Lang.t(
                        "Skill disabled, missing, changed or ambiguous. Check the selection.",
                        "Навык отключён, недоступен, изменился или неоднозначен. Проверьте"
                                + " выбор."));
    }
}
