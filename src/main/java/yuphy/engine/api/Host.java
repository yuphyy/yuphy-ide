// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.api;

import yuphy.engine.common.Cancel;
import yuphy.engine.git.GitStyle;
import yuphy.engine.process.ProcessLauncher;

import java.net.http.HttpClient;
import java.nio.file.Path;

/** Everything the engine needs from the program around it. */
public interface Host extends ProcessLauncher {
    /** Admission point before each new action. Never called on the UI thread. */
    default void beforeStep(Cancel cancel) {
        cancel.check();
    }

    /**
     * A provider with its key and model, by its id in the settings; the main one when there is no
     * such id.
     */
    ModelConnection connection(String id);

    /** Agents that may work for the agent of a chat; an empty team when it works alone. */
    default TeamSetup team() {
        return TeamSetup.NONE;
    }

    /**
     * An agent of the team that is not a model of a provider; null when the connection of the role
     * is an ordinary one.
     *
     * @param chat folder of the chat
     * @param rules what it must know about its place in the team
     * @param memory a folder of its own for this task, null when it is asked only once
     */
    default OutsideAgent outside(
            ProjectInfo project,
            Path chat,
            Role role,
            Access access,
            String title,
            String rules,
            Path memory) {
        return null;
    }

    /** Opt in only if the host can show a choice and deliver a text reply to AgentEvents.ask. */
    default boolean supportsUserQuestions() {
        return false;
    }

    /** Optional, explicitly previewed data for the first model call of one local task. */
    default String sharedTaskContext() {
        return "";
    }

    /** The user wants agents to propose what to keep in AGENTS.md. */
    default boolean remembers() {
        return false;
    }

    /** Rules for commits and branches from the settings. */
    default GitStyle gitStyle() {
        return GitStyle.DEFAULT;
    }

    /** MCP servers as JSON from the protected storage, or an empty string; may be slow. */
    String mcpServers();

    /** HTTP client that follows the proxy and certificate settings of the system. */
    HttpClient httpClient();

    /** Root folder for chat history and attached files. */
    Path dataDir();

    /** Folder with the installed skills, one subfolder per skill. */
    Path skillsDir();

    /** Immutable, role-specific requirements for a single local task answer. */
    default String taskBrief(boolean reviewer) {
        return "";
    }

    /** Managed checkout with local-only tools and stricter path checks. */
    default boolean taskWorkspace(ProjectInfo project) {
        return false;
    }

    /** Limits for this operation. A narrower host may return a new revision to revoke a grant. */
    default CapabilityPolicy toolPolicy(ProjectInfo project) {
        return taskWorkspace(project) ? CapabilityPolicy.TASK : CapabilityPolicy.CHAT;
    }

    /** Whether the user has asked to work with Git in this project. */
    default boolean gitEnabled(ProjectInfo project) {
        return !project.talk();
    }

    /** What a command of the agent prints, line by line, while it runs. */
    default void commandOutput(ProjectInfo project, String text) {}

    /** Files of the project may have changed. */
    default void projectChanged(ProjectInfo project) {}

    /**
     * The agent waits for a permission or has finished: draw attention if the chat is not visible.
     */
    default void attention(ProjectInfo project, String text) {}

    void log(String message, Throwable error);
}
