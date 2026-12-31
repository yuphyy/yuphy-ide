// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import yuphy.engine.common.Platform;
import yuphy.engine.common.Secrecy;
import yuphy.engine.common.Texts;
import yuphy.engine.material.SourceRef;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/** Paths in calls: what they mean and whether the agent may read or change what is there. */
public final class ProjectPaths {
    boolean task;
    private final Path base;
    private final Path chatDir;
    private final Path skillsDir;
    private final boolean talk;
    private final boolean readsEverything;
    private final FileWalk files;

    /**
     * @param base the project, or the folder of the chat for an ordinary conversation
     */
    ProjectPaths(
            Path base,
            Path chatDir,
            Path skillsDir,
            boolean talk,
            boolean readsEverything,
            FileWalk files) {
        this.base = base;
        this.chatDir = chatDir;
        this.skillsDir = skillsDir;
        this.talk = talk;
        this.readsEverything = readsEverything;
        this.files = files;
    }

    Path base() {
        return base;
    }

    /** A path as the user knows it: relative to the project when it is inside. */
    String shown(String path) {
        if (path == null) return "";
        try {
            Path p = resolve(path);
            return p.startsWith(base) && !p.equals(base)
                    ? Texts.slashes(base.relativize(p))
                    : p.startsWith(chatDir) ? Texts.slashes(chatDir.relativize(p)) : path;
        } catch (ToolError e) {
            return path;
        }
    }

    String label(Path f) {
        return f.startsWith(base) ? Texts.slashes(base.relativize(f)) : Texts.slashes(f);
    }

    // ---- paths

    Path resolve(String s) {
        String t = s.trim();
        if (t.length() >= 2 && t.startsWith("`") && t.endsWith("`"))
            t = t.substring(1, t.length() - 1);
        if (Platform.WINDOWS && t.matches("/[a-zA-Z]/.*"))
            t = t.charAt(1) + ":" + t.substring(2); // Git Bash: /c/Users
        try {
            Path p = Path.of(t);
            return (p.isAbsolute() ? p : base.resolve(p)).normalize();
        } catch (InvalidPathException e) {
            throw new ToolError("Invalid path: " + s);
        }
    }

    /** The path with symbolic links resolved; the missing end of a new file is kept as it is. */
    private static Path real(Path p) {
        Path existing = p;
        while (existing != null && !Files.exists(existing)) existing = existing.getParent();
        if (existing == null) return p;
        try {
            Path r = existing.toRealPath();
            return existing.equals(p) ? r : r.resolve(existing.relativize(p));
        } catch (IOException e) {
            return p;
        }
    }

    private static boolean within(Path real, Path root) {
        return real.startsWith(real(root));
    }

    static boolean secret(Path file) {
        return Secrecy.isSecretFile(file.getFileName().toString())
                || (Files.isSymbolicLink(file) && Secrecy.isSecretFile(real(file).toString()));
    }

    Path readFile(String s) {
        String t = s.trim();
        if (t.length() >= 2 && t.startsWith("`") && t.endsWith("`"))
            t = t.substring(1, t.length() - 1);
        if (!t.startsWith("@chat/")) return readable(s);
        String name = t.substring(6);
        if (name.isBlank()
                || name.contains("/")
                || name.contains("\\")
                || name.contains(":")
                || name.equals(".")
                || name.equals("..")) throw new ToolError("Invalid chat attachment");
        return readable(real(chatDir).resolve(name).toString());
    }

    Path readable(String s) {
        Path p = resolve(s);
        Path r = real(p);
        if (within(r, base) || within(r, chatDir) || within(r, skillsDir) || readsEverything)
            return p;
        throw new ToolError(
                "Access denied: "
                        + s
                        + (talk
                                ? " is not a file of this conversation. Only the files the user"
                                        + " attached and the skills can be read."
                                : " is outside the project. Only the project, the chat folder and"
                                        + " the skills can be read."));
    }

    SourceRef source(Path file, String project, long max) throws IOException {
        var owner = new SourceRef.Owner(project, chatDir.getFileName().toString(), "tool", "");
        if (!file.startsWith(chatDir) && file.startsWith(real(chatDir)))
            return SourceRef.local(real(chatDir), file, SourceRef.Origin.CHAT, owner, null, max);
        if (file.startsWith(chatDir))
            return SourceRef.local(chatDir, file, SourceRef.Origin.CHAT, owner, null, max);
        if (file.startsWith(base))
            return SourceRef.local(base, file, SourceRef.Origin.PROJECT, owner, null, max);
        if (file.startsWith(skillsDir))
            return SourceRef.local(skillsDir, file, SourceRef.Origin.SKILL, owner, null, max);
        if (readsEverything)
            return SourceRef.local(
                    file.getParent(), file, SourceRef.Origin.EXTERNAL, owner, null, max);
        throw SourceRef.denied();
    }

    Path writable(String s) {
        Path p = resolve(s);
        Path r = real(p);
        if (task
                && !yuphy.engine.file.TaskFiles.safe(base, p)
                && !yuphy.engine.file.TaskFiles.safe(chatDir, p))
            throw new ToolError("Access denied: unsafe task path " + s);
        if (!within(r, base) && !within(r, chatDir)) {
            throw new ToolError(
                    "Access denied: "
                            + s
                            + (talk
                                    ? " is not in the folder of this conversation. Files can be"
                                            + " created only there."
                                    : " is outside the project. Files can be changed only in the"
                                            + " project and in the chat folder."));
        }
        for (Path part : r) {
            if (part.toString().equalsIgnoreCase(".git"))
                throw new ToolError(
                        "Files inside .git cannot be changed directly: use git commands.");
        }
        return p;
    }

    /** A file that must be there. */
    Path existing(String s) {
        Path p = readable(s);
        if (!Files.isRegularFile(p)) throw new ToolError("File not found: " + s + similar(p));
        return p;
    }

    /** The folder or the file of the argument "path", the project by default. */
    Path searchRoot(ToolArguments a) {
        String p = a.text("path");
        Path root = p == null || p.isBlank() ? base : readable(p);
        if (!Files.exists(root)) throw new ToolError("Folder not found: " + p);
        return root;
    }

    /** ". Did you mean …" with files of the same name elsewhere in the project. */
    String similar(Path missing) {
        if (missing.getFileName() == null) return "";
        String name = missing.getFileName().toString();
        List<String> found = new ArrayList<>();
        try {
            files.walk(
                    base,
                    f -> {
                        if (f.getFileName().toString().equalsIgnoreCase(name))
                            found.add(Texts.slashes(base.relativize(f)));
                        return found.size() < 5;
                    });
        } catch (IOException ignored) {
            // the hint is shorter then
        }
        return found.isEmpty() ? "" : ". Did you mean " + String.join(", ", found) + "?";
    }
}
