// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import yuphy.engine.api.Access;
import yuphy.engine.api.AgentConfig;
import yuphy.engine.api.Host;
import yuphy.engine.api.ProjectInfo;
import yuphy.engine.common.Cancel;
import yuphy.engine.file.TextFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** What the tools of one answer share: the project, the rights, the limits and the changes. */
public final class ToolContext {
    static final long MAX_TEXT_FILE = 20L * 1024 * 1024;
    static final long MAX_IMAGE = 8L * 1024 * 1024;

    private final Host host;
    private final ProjectInfo project;
    private final AgentConfig config;
    private final Path chatDir;
    private final Access access;
    private final boolean mayEdit;
    private final Cancel cancel;
    private final FileWalk files;
    private final ProjectPaths paths;
    private final FileChanges changes;
    private boolean documents;
    private boolean ranCommands;

    /**
     * @param looks looks at the work of others: may run commands, but changes no files
     */
    public ToolContext(
            Host host,
            ProjectInfo project,
            AgentConfig config,
            Path chatDir,
            boolean looks,
            Cancel cancel) {
        this.host = host;
        this.project = project;
        this.config = config;
        this.chatDir = chatDir.toAbsolutePath().normalize();
        this.access = config.access();
        this.cancel = cancel;
        this.mayEdit = !looks && access.mayEdit();
        this.files = new FileWalk(cancel);
        this.paths =
                new ProjectPaths(
                        project.talk() ? this.chatDir : project.base(),
                        this.chatDir,
                        host.skillsDir().toAbsolutePath().normalize(),
                        project.talk(),
                        access == Access.FULL && !host.taskWorkspace(project),
                        files);
        this.paths.task = host.taskWorkspace(project);
        this.changes = new FileChanges(() -> host.projectChanged(project));
    }

    public boolean canEdit() {
        return mayEdit;
    }

    public boolean canRun() {
        return access.mayRun();
    }

    /**
     * The conversation is about documents: an agent that writes code does without the tools for
     * them.
     */
    public boolean documents() {
        return documents;
    }

    public void documents(boolean on) {
        documents = on;
    }

    public FileChanges changes() {
        return changes;
    }

    public boolean ranCommands() {
        return ranCommands;
    }

    public void ranCommands(boolean ran) {
        ranCommands |= ran;
    }

    Host host() {
        return host;
    }

    ProjectInfo project() {
        return project;
    }

    AgentConfig config() {
        return config;
    }

    Cancel cancel() {
        return cancel;
    }

    ProjectPaths paths() {
        return paths;
    }

    FileWalk files() {
        return files;
    }

    /** Files of the agent itself in the folder of the chat. */
    Path scratch() {
        return chatDir.resolve(".agent");
    }

    /** One result must not take more than about a sixth of the context. */
    int maxOutput() {
        return Math.max(6_000, Math.min(80_000, config.contextTokens() / 2));
    }

    void requireEditing() {
        if (!canEdit()) throw new ToolError("Editing is turned off in the settings.");
    }

    /** Null for a binary or a very large file. */
    static TextFile editable(Path f) throws IOException {
        return Files.size(f) > MAX_TEXT_FILE ? null : TextFile.read(f);
    }
}
