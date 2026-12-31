// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine;

import yuphy.engine.api.ProjectInfo;
import yuphy.engine.common.Cancel;
import yuphy.engine.common.Lang;
import yuphy.engine.common.Texts;
import yuphy.engine.material.ChatCopy;
import yuphy.engine.material.MaterialWork;
import yuphy.engine.material.SourceRef;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;

/** Files the user adds to a message. */
public final class Attachments {
    private static final long MAX_SIZE = ChatCopy.MAX_SIZE;
    private static final int MAX_NAME = 120;

    /**
     * @param name relative to the project for its files, the bare name for the others
     */
    public record Offer(Path path, String name, boolean folder, SourceRef.Stamp stamp) {}

    /**
     * @param ofProject the agent reads the file in its place; otherwise it is a copy in the folder
     *     of the chat
     */
    public record Attached(Path path, String name, boolean ofProject, SourceRef.Link link) {}

    private Attachments() {}

    /** What can be attached; a folder outside the project cannot. */
    public static List<Offer> offer(ProjectInfo project, List<Path> paths) {
        List<Offer> out = new ArrayList<>();
        for (Path p : paths) {
            Path f = p.toAbsolutePath().normalize();
            SourceRef.Stamp stamp = null;
            try {
                stamp = SourceRef.Stamp.of(f);
            } catch (IOException | SecurityException unavailable) {
                // Keep the name for a removable chip, but never bind a later replacement.
            }
            boolean ofProject = f.startsWith(project.base()),
                    folder = stamp != null && stamp.folder();
            if (folder && !ofProject) continue;
            out.add(
                    new Offer(
                            f,
                            ofProject
                                    ? Texts.slashes(project.base().relativize(f))
                                    : f.getFileName().toString(),
                            folder,
                            stamp));
        }
        return out;
    }

    /**
     * Files of the project stay where they are, the others are copied into the folder of the chat.
     */
    static Attached attach(ProjectInfo project, Path chatDir, Path file) throws IOException {
        return attach(
                project,
                chatDir,
                file,
                SourceRef.Stamp.of(file),
                0,
                0,
                "",
                new MaterialWork(),
                new Cancel(),
                () -> true);
    }

    static Attached attach(
            ProjectInfo project,
            Path chatDir,
            Path file,
            SourceRef.Stamp stamp,
            int from,
            int to,
            String recipient,
            MaterialWork work,
            Cancel cancel,
            BooleanSupplier current)
            throws IOException {
        cancel.check();
        if (stamp == null
                || !current.getAsBoolean()
                || !file.normalize().equals(file)
                || from < 0
                || to < from
                || (from == 0 && to != 0)) throw SourceRef.denied();
        boolean local = file.startsWith(project.base());
        var owner =
                new SourceRef.Owner(
                        project.key(), chatDir.getFileName().toString(), "work", recipient);
        if (stamp.folder()) {
            if (!local
                    || from != 0
                    || !file.toRealPath().equals(file)
                    || !SourceRef.Stamp.of(file).equals(stamp)) throw SourceRef.denied();
            return new Attached(file, Texts.slashes(project.base().relativize(file)), true, null);
        }
        if (!local && from > 0)
            throw new EngineException(
                    Lang.t(
                            "Only project files support line selections. Attach a separate"
                                    + " excerpt.",
                            "Выбор строк доступен для файлов проекта. Приложите фрагмент отдельным"
                                    + " файлом."));
        if (!local && stamp.size() > MAX_SIZE)
            throw new EngineException(
                    Lang.t("The file is larger than 50 MB.", "Файл больше 50 МБ."));
        Path root = local ? project.base() : file.getParent();
        var ref =
                SourceRef.local(
                        root,
                        file,
                        local ? SourceRef.Origin.PROJECT : SourceRef.Origin.EXTERNAL,
                        owner,
                        stamp,
                        local ? Long.MAX_VALUE : MAX_SIZE);
        if (!local) {
            Path copy =
                    ChatCopy.save(
                            ref,
                            chatDir,
                            safeName(file.getFileName().toString()),
                            work,
                            cancel,
                            current);
            ref = SourceRef.local(chatDir, copy, SourceRef.Origin.CHAT, owner, null, MAX_SIZE);
        }
        if (!current.getAsBoolean()) throw SourceRef.denied();
        var selected = ref.pin(cancel);
        return new Attached(
                selected.path(),
                selected.name(),
                local,
                new SourceRef.Link(
                        selected, Math.max(1, from), from == 0 ? Integer.MAX_VALUE : to));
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
            int cut = MAX_NAME - ext.length();
            if (Character.isHighSurrogate(name.charAt(cut - 1))) cut--;
            name = name.substring(0, cut) + ext;
        }
        return name;
    }
}
