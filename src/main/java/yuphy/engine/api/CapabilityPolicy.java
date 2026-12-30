// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.api;

import yuphy.engine.common.Lang;

import java.util.Set;

/** Host-computed restrictions, never populated from model arguments or a server manifest. */
public record CapabilityPolicy(
        Mode mode,
        Set<Effect> effects,
        String role,
        Access ceiling,
        boolean trusted,
        boolean organizationAllows,
        String revision) {
    public enum Mode {
        CHAT,
        TASK,
        ANALYSIS
    }

    public enum Effect {
        READ_SELECTED,
        READ_PROJECT,
        PROPOSE,
        WRITE,
        SETTINGS,
        PROCESS,
        NETWORK_READ,
        EXTERNAL_WRITE,
        SEND_EXCERPT,
        SEND_ORIGINAL,
        SEND_HIDDEN,
        RECOGNIZE,
        DELEGATE,
        UNKNOWN
    }

    public enum Decision {
        DENY,
        ASK,
        ALLOW
    }

    private static final Set<Effect> NATIVE =
            Set.of(
                    Effect.READ_SELECTED,
                    Effect.READ_PROJECT,
                    Effect.PROPOSE,
                    Effect.WRITE,
                    Effect.PROCESS,
                    Effect.NETWORK_READ,
                    Effect.DELEGATE);
    public static final CapabilityPolicy CHAT = standard(Mode.CHAT);
    public static final CapabilityPolicy TASK = standard(Mode.TASK);
    public static final CapabilityPolicy ANALYSIS =
            new CapabilityPolicy(
                    Mode.ANALYSIS, Set.of(), "", Access.READ, false, false, "analysis");

    public CapabilityPolicy {
        effects = effects == null ? Set.of() : Set.copyOf(effects);
    }

    private static CapabilityPolicy standard(Mode mode) {
        return new CapabilityPolicy(mode, NATIVE, "", Access.FULL, true, true, "standard");
    }

    public static CapabilityPolicy current(Host host, ProjectInfo project) {
        CapabilityPolicy policy = host.toolPolicy(project);
        if (policy == null || policy.mode == null) return ANALYSIS;
        // A delegating host may forward a default policy from outside the task.
        if (host.taskWorkspace(project) && policy.mode == Mode.CHAT)
            return new CapabilityPolicy(
                    Mode.TASK,
                    policy.effects,
                    policy.role,
                    policy.ceiling,
                    policy.trusted,
                    policy.organizationAllows,
                    policy.revision);
        return policy;
    }

    /** Only the existing manually configured chat path can open an arbitrary server. */
    public boolean manualServers() {
        return equals(CHAT);
    }

    public String reason() {
        if (mode == Mode.TASK)
            return Lang.t(
                    "User-configured MCP servers cannot be confined to this task. Use Local MCP in"
                            + " the task chat for a page from a commit.",
                    "IDE не может ограничить настроенные MCP-серверы папкой задачи. Для чтения"
                            + " страницы из коммита откройте «Локальный MCP» в чате задачи.");
        if (mode == Mode.ANALYSIS)
            return Lang.t(
                    "Analysis uses no tools or MCP servers.",
                    "Анализ выполняется без инструментов и MCP-серверов.");
        return Lang.t(
                "The current policy does not allow this MCP connection.",
                "Текущие ограничения не позволяют подключить этот MCP-сервер.");
    }

    /** Access is necessary, but can never add an effect missing from the host's allowlist. */
    public Decision decide(Access access, Effect effect) {
        if (access == null
                || ceiling == null
                || mode == null
                || mode == Mode.ANALYSIS
                || !trusted
                || !organizationAllows
                || revision == null
                || revision.isBlank()
                || effect == null
                || effect == Effect.UNKNOWN
                || !effects.contains(effect)) return Decision.DENY;
        boolean observer = Role.HELP.equals(role) || Role.REVIEW.equals(role);
        if (!observer && !"".equals(role) && !Role.WORK.equals(role)) return Decision.DENY;
        return switch (effect) {
            case READ_PROJECT, READ_SELECTED, PROPOSE -> Decision.ALLOW;
            case WRITE, SETTINGS ->
                    !observer && access.mayEdit() && ceiling.mayEdit()
                            ? Decision.ALLOW
                            : Decision.DENY;
            case PROCESS -> {
                if (observer || !access.mayRun() || !ceiling.mayRun()) yield Decision.DENY;
                yield access == Access.ASK || ceiling == Access.ASK ? Decision.ASK : Decision.ALLOW;
            }
            case DELEGATE -> observer ? Decision.DENY : Decision.ALLOW;
            case NETWORK_READ -> Decision.ALLOW;
            default -> Decision.DENY;
        };
    }
}
