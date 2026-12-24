// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine;

import yuphy.engine.api.ProjectInfo;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Texts;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Files the user adds to a message. */
public final class Attachments {
    private static final long MAX_SIZE = 50L * 1024 * 1024;
    private static final int MAX_NAME = 120;

    /**
     * @param name relative to the project for its files, the bare name for the others
     */
    public record Offer(Path path, String name, boolean folder) {}

    /**
     * @param ofProject the agent reads the file in its place; otherwise it is a copy in the folder
     *     of the chat
     */
    public record Attached(Path path, String name, boolean ofProject) {}

    private Attachments() {}

    /** What can be attached; a folder outside the project cannot. */
    public static List<Offer> offer(ProjectInfo project, List<Path> paths) {
        List<Offer> out = new ArrayList<>();
        for (Path p : paths) {
            Path f = p.toAbsolutePath().normalize();
            boolean ofProject = f.startsWith(project.base()), folder = Files.isDirectory(f);
            if (folder && !ofProject) continue;
            out.add(
                    new Offer(
                            f,
                            ofProject
                                    ? Texts.slashes(project.base().relativize(f))
                                    : f.getFileName().toString(),
                            folder));
        }
        return out;
    }

    /**
     * Files of the project stay where they are, the others are copied into the folder of the chat.
     */
    static Attached attach(ProjectInfo project, Path chatDir, Path file) throws IOException {
        if (file.startsWith(project.base()))
            return new Attached(file, Texts.slashes(project.base().relativize(file)), true);
        if (!Files.isRegularFile(file))
            throw new EngineException(
                    Lang.t("The file was not found: ", "Файл не найден: ") + file);
        if (Files.size(file) > MAX_SIZE)
            throw new EngineException(
                    Lang.t("The file is larger than 50 MB.", "Файл больше 50 МБ."));
        Path copy = free(chatDir, safeName(file.getFileName().toString()));
        Files.copy(file, copy);
        return new Attached(copy, copy.getFileName().toString(), false);
    }

    static String safeName(String name) {
        if (name == null) name = "";
        name = name.replace('\\', '/');
        name = name.substring(name.lastIndexOf('/') + 1);
        name = name.replaceAll("[\\x00-\\x1f<>:\"/\\\\|?*]", "_").trim();
        while (name.startsWith(".")) name = name.substring(1);
        name = name.trim();
        if (name.isEmpty()) name = "file";
        if (name.length() > MAX_NAME) {
            String ext = Texts.extension(name);
            if (ext.length() > 20) ext = "";
            name = name.substring(0, MAX_NAME - ext.length()) + ext;
        }
        return name;
    }

    /** "report.pdf", "report (2).pdf"… */
    private static Path free(Path dir, String name) {
        String ending = Texts.extension(name),
                start = name.substring(0, name.length() - ending.length());
        Path f = dir.resolve(name);
        for (int i = 2; Files.exists(f); i++) f = dir.resolve(start + " (" + i + ")" + ending);
        return f;
    }
}
