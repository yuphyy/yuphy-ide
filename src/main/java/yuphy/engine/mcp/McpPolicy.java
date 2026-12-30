// Copyright (c) 2026 Abibulla Akimov. GPL-3.0-only. See NOTICE.md for attribution under 7(b).
package yuphy.engine.mcp;

import yuphy.engine.api.Access;
import yuphy.engine.api.CapabilityPolicy;
import yuphy.engine.api.CapabilityPolicy.Effect;
import yuphy.engine.api.CapabilityPolicy.Mode;

import java.util.Set;
import java.util.stream.Stream;

/**
 * Contract for an IDE-controlled adapter. Manual MCP transports cannot supply this evidence.
 * Identities and canonical targets must come from the trusted resolver, never the manifest.
 */
public final class McpPolicy {
    private McpPolicy() {}

    public record Identity(
            String project,
            String task,
            String worktree,
            String environment,
            String machine,
            String server,
            String tool,
            String configuration,
            String version,
            String snapshot) {
        private boolean complete() {
            return Stream.of(
                            project,
                            task,
                            worktree,
                            environment,
                            machine,
                            server,
                            tool,
                            configuration,
                            version,
                            snapshot)
                    .allMatch(McpPolicy::known);
        }
    }

    public record Selection(
            String document,
            Set<Integer> pages,
            Set<String> sheets,
            boolean original,
            boolean hidden) {
        public Selection {
            if (pages != null) pages = Set.copyOf(pages);
            if (sheets != null) sheets = Set.copyOf(sheets);
        }

        private boolean bounded() {
            return known(document)
                    && pages != null
                    && sheets != null
                    && !original
                    && !hidden
                    && (!pages.isEmpty() || !sheets.isEmpty())
                    && pages.stream().allMatch(p -> p > 0)
                    && sheets.stream().allMatch(McpPolicy::known);
        }
    }

    public record Request(
            Identity identity,
            Effect declared,
            Selection selection,
            String recipient,
            String arguments) {}

    /**
     * The executor verifies the machine, target, actual effect and permitted data independently.
     */
    public record Evidence(
            Identity identity,
            Effect actual,
            Selection selection,
            String recipient,
            boolean verifiedLocalAdapter,
            boolean confined,
            boolean secretFree) {}

    public record Snapshot(
            CapabilityPolicy policy, Access access, Request request, Evidence evidence) {}

    private static boolean known(String field) {
        return field != null && !field.isBlank();
    }

    /** First candidate subset: selected visible pages/sheets, without any external channel. */
    public static boolean eligible(Snapshot snapshot) {
        if (snapshot == null
                || snapshot.policy() == null
                || snapshot.policy().mode() != Mode.TASK
                || snapshot.policy().decide(snapshot.access(), Effect.READ_SELECTED)
                        != CapabilityPolicy.Decision.ALLOW) return false;
        Request r = snapshot.request();
        Evidence e = snapshot.evidence();
        return r != null
                && e != null
                && r.identity() != null
                && r.identity().complete()
                && r.identity().equals(e.identity())
                && r.declared() == Effect.READ_SELECTED
                && e.actual() == r.declared()
                && r.selection() != null
                && r.selection().bounded()
                && r.selection().equals(e.selection())
                && "local".equals(r.recipient())
                && r.recipient().equals(e.recipient())
                && known(r.arguments())
                && e.verifiedLocalAdapter()
                && e.confined()
                && e.secretFree();
    }

    /**
     * Created only on an explicit decision. Never serialized or transferable to a new operation.
     */
    public static final class Approval {
        private final Snapshot approved;
        private boolean used;

        private Approval(Snapshot approved) {
            this.approved = approved;
        }

        public synchronized boolean consume(Snapshot current) {
            if (used) return false;
            used = true;
            return eligible(current) && approved.equals(current);
        }
    }

    public static Approval confirm(Snapshot snapshot, boolean consent) {
        return consent && eligible(snapshot) ? new Approval(snapshot) : null;
    }
}
