// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.tool;

import yuphy.engine.api.Access;
import yuphy.engine.api.AgentConfig;
import yuphy.engine.api.CapabilityPolicy;
import yuphy.engine.api.CapabilityPolicy.Decision;
import yuphy.engine.api.CapabilityPolicy.Effect;
import yuphy.engine.api.Host;
import yuphy.engine.api.ProjectInfo;
import yuphy.engine.common.Cancel;
import yuphy.engine.file.TextFile;
import yuphy.engine.material.SourceRef;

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
    private final boolean looks;
    private final CapabilityPolicy policy;
    private final Cancel cancel;
    private final FileWalk files;
    private final ProjectPaths paths;
    private final FileChanges changes;
    final ReadSession reads = new ReadSession(this);

    public void attachments(java.util.List<SourceRef.Link> links, String connection)
            throws IOException {
        if (!links.isEmpty())
            reads.bind(
                    links,
                    new SourceRef.Owner(
                            project.key(),
                            chatDir.getFileName().toString(),
                            looks ? "review" : "work",
                            connection));
    }

    public byte[] imageBytes(Path file) throws IOException {
        return reads.imageBytes(file);
    }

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
        this.looks = looks;
        this.policy = CapabilityPolicy.current(host, project);
        this.files = new FileWalk(cancel);
        this.paths =
                new ProjectPaths(
                        project.talk() ? this.chatDir : project.base(),
                        this.chatDir,
                        host.skillsDir().toAbsolutePath().normalize(),
                        project.talk(),
                        access == Access.FULL && policy.manualServers() && !looks,
                        files);
        this.paths.task = host.taskWorkspace(project);
        this.changes = new FileChanges(() -> host.projectChanged(project));
    }

    public CapabilityPolicy policy() {
        return policy;
    }

    public boolean current() {
        return policy.equals(CapabilityPolicy.current(host, project));
    }

    public boolean manualServers() {
        return !looks && policy.manualServers() && current();
    }

    public boolean allows(Effect effect) {
        return current() && policy.decide(access, effect) != Decision.DENY;
    }

    public boolean canEdit() {
        return !looks && allows(Effect.WRITE);
    }

    public boolean canRun() {
        return allows(Effect.PROCESS);
    }

    public boolean confirmCommand() {
        return policy.decide(access, Effect.PROCESS) == Decision.ASK;
    }

    public boolean rememberCommands() {
        return policy.manualServers() && !looks;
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

    Path chatRoot() {
        return chatDir;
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
